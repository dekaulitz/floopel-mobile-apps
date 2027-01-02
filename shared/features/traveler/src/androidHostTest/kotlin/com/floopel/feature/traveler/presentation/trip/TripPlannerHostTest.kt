package com.floopel.feature.traveler.presentation.trip

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerItineraryRepository
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlin.test.*
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TripPlannerHostTest {
    @Test fun dayEditorDoesNotMutateTheTripUntilAcceptedAndKeepsTheFirstDay() {
        val original = RouteEditor()
        original.start(null, false, "Asia/Jakarta")
        original.dates("2027-01-23", "2027-01-23")
        val first = CatalogEntry("first", "first", "A", null, CatalogKind.SPOT, null)
        val second = first.copy(id = "second", title = "B")
        original.change(original.schedule.append(0, listOf(first)), 0)
        val before = original.schedule
        val dismissed = original.editDays(1, append = true)
        dismissed.change(dismissed.schedule.append(1, listOf(second)), 1)
        assertEquals(before, original.schedule)
        assertEquals("2027-01-23", original.end)
        val accepted = original.editDays(1, append = true)
        assertTrue(accepted.schedule.days[1].visits.isEmpty())
        accepted.change(accepted.schedule.append(1, listOf(second)), 1)
        original.adoptDays(accepted)
        assertEquals(before.days.first(), original.schedule.days.first())
        assertEquals("2027-01-24", original.end)
        assertEquals("second", original.schedule.days[1].visits.single().spotId)
        assertEquals(1, original.selected)
    }

    private val dispatcher = StandardTestDispatcher()
    private val owners = ViewModelStore()
    @BeforeTest fun start() = Dispatchers.setMain(dispatcher)
    @AfterTest fun finish() {
        owners.clear()
        Dispatchers.resetMain()
    }

    private class Fixture {
        val base = TravelerFixture()
        val source = base.plan.copy(stops = base.plan.stops.map { it.copy(note = "Keep", arriveTime = "08:00") })
        var saved: OwnedItineraryDetail? = null
        var creates = 0
        var additions = 0
        var failOnce = false
        var issuedTrip: Pair<String, TripDraft>? = null
        val itineraries = object : TravelerItineraryRepository by base.itineraries {
            override suspend fun detail(id: String): CatalogResult<OwnedItineraryDetail> =
                if (id == source.itinerary.id) CatalogResult.Ready(source)
                else saved?.takeIf { it.itinerary.id == id }?.let { CatalogResult.Ready(it) } ?: CatalogResult.HttpError(404)

            override suspend fun create(draft: ItineraryDraft): ItineraryWriteResult<OwnedItineraryDetail> {
                creates++
                val entry = OwnedItinerary("copy", draft.title, 0, 0, emptyList(), draft.description, isOwner = true)
                val route = OwnedItineraryDetail(entry, emptyList())
                saved = route
                return ItineraryWriteResult.Completed(route.copy(stopsLoaded = false))
            }

            override suspend fun addStop(id: String, spotId: String, day: Int, arriveTime: String, note: String): ItineraryWriteResult<OwnedItineraryDetail> {
                assertEquals("copy", id)
                val current = requireNotNull(saved)
                additions++
                val visit = OwnedStop("id-$additions", spotId, spotId, day, current.stops.count { it.day == day })
                val next = current.copy(stops = current.stops + visit)
                saved = next
                return ItineraryWriteResult.Completed(next)
            }

            override suspend fun updateStop(id: String, stop: OwnedStop): CatalogResult<OwnedItineraryDetail> {
                assertEquals("copy", id)
                if (failOnce) {
                    failOnce = false
                    return CatalogResult.NetworkError
                }
                val current = requireNotNull(saved)
                val next = current.copy(stops = current.stops.map { if (it.id == stop.id) stop else it })
                saved = next
                return CatalogResult.Ready(next)
            }

            override suspend fun titleDay(id: String, day: Int, title: String): CatalogResult<OwnedItineraryDetail> {
                assertEquals("copy", id)
                val current = requireNotNull(saved)
                val next = current.copy(dayTitles = current.dayTitles + (day to title))
                saved = next
                return CatalogResult.Ready(next)
            }
        }
        val trips = object : TravelerTripRepository by base.trips {
            override suspend fun create(itineraryId: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                assertNull(issuedTrip)
                issuedTrip = itineraryId to draft
                return CatalogResult.Ready(base.trip.copy(workingItineraryId = itineraryId))
            }
        }
        val runtime = base.runtime.let { r -> TravelerRuntime(r.identity, r.catalog, itineraries, r.distribution, trips,
            r.notifications, r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup) }
    }

    @Test fun previewingAnItineraryRequiresCurrentOwnershipAndACompleteRouteWithoutWriting() = runTest(dispatcher) {
        val f = Fixture()
        val planner = TripPlanner(f.runtime, this, dispatcher)
        val owned = f.source.copy(itinerary = f.source.itinerary.copy(id = "preview", isOwner = true))
        f.saved = owned
        assertEquals(owned, planner.source("preview").value)
        f.saved = owned.copy(itinerary = owned.itinerary.copy(isOwner = false))
        assertNull(planner.source("preview").value)
        f.saved = owned.copy(stopsLoaded = false)
        assertNull(planner.source("preview").value)
        f.saved = owned.copy(stops = emptyList())
        assertNull(planner.source("preview").value)
        assertEquals(0, f.creates)
        assertEquals(0, f.additions)
        assertNull(f.issuedTrip)
    }

    @Test fun switchingToAnItineraryKeepsTheUnsavedRouteUntilReplacementIsConfirmed() {
        val editor = RouteEditor()
        editor.start(null, false, "Asia/Jakarta")
        val spot = CatalogEntry("first", "first", "A", null, CatalogKind.SPOT, null)
        assertFalse(editor.hasCustomVisits)
        editor.change(editor.schedule.append(0, listOf(spot)), 0)
        val original = editor.schedule
        val owned = Fixture().source
        editor.choose(owned)
        assertTrue(editor.hasCustomVisits)
        editor.choose(null)
        assertEquals(original, editor.schedule)
    }

    @Test fun freshPublicRouteIsSavedOnceBeforeTripAndDescriptionIsOptIn() = runTest {
        val f = Fixture()
        val vm = TravelerViewModel(f.runtime, worker = dispatcher, now = {
            Instant.parse("2027-01-10T02:00:00Z").toEpochMilliseconds()
        }).also { owners.put("test", it) }
        advanceUntilIdle()
        vm.open(TravelerRoute(Destination.TRIP_FORM, extra = "public"))
        advanceUntilIdle()
        assertEquals(TripCreationRecovery(null, null), vm.state.value.tripRecovery.value)
        val timetable = TripSchedule(listOf(VisitDay("Free time"), VisitDay())).append(1, listOf(f.base.spot))
        val draft = TripDraft("Public trip", "2027-01-22", "2027-01-23", "Asia/Jakarta", TripVisibility.PUBLIC,
            "2027-01-10T03:00:00Z", "2027-01-21T11:00:00Z")
        vm.submitTripPlan(draft, null, timetable)
        advanceUntilIdle()
        assertEquals(0, f.creates)
        vm.showTripCreationPanel(TripCreationPanel.REVIEW)
        repeat(2) { vm.submitTripPlan(draft, null, timetable) }
        advanceUntilIdle()
        assertEquals(1, f.creates)
        assertEquals(1, f.additions)
        assertEquals("Free time", f.saved?.dayTitles?.get(1))
        assertEquals("09:00", f.saved?.stops?.single()?.arriveTime)
        assertEquals("copy" to draft, f.issuedTrip)
        assertEquals(Destination.TRIP, vm.state.value.route.destination)
    }

    @Test fun reviewedScheduleUsesOnlySavedIdsAndSeparatesNotesFromTimes() = runTest {
        val f = Fixture()
        val vm = TravelerViewModel(f.runtime, worker = dispatcher, now = {
            Instant.parse("2027-01-10T02:00:00Z").toEpochMilliseconds()
        }).also { owners.put("review", it) }
        advanceUntilIdle()
        vm.open(TravelerRoute(Destination.TRIP_FORM, extra = "public"))
        advanceUntilIdle()
        val visit = f.source.stops.single().copy(note = "  East gate  ", durationMinutes = 30,
            tips = "Private tip", travelNote = "Private directions")
        val timetable = f.source.schedule().day(0, listOf(visit))
        val draft = TripDraft("Public trip", "2027-01-22", "2027-01-23", "Asia/Jakarta", TripVisibility.PUBLIC,
            "2027-01-10T03:00:00Z", "2027-01-21T11:00:00Z")
        vm.submitTripPlan(draft, null, timetable, ScheduleSharing(notes = true))
        advanceUntilIdle()
        assertEquals(0, f.creates)
        vm.showTripCreationPanel(TripCreationPanel.REVIEW)
        vm.submitTripPlan(draft, null, timetable, ScheduleSharing(notes = true))
        advanceUntilIdle()
        val saved = assertNotNull(f.saved)
        val stop = saved.stops.single()
        assertNotEquals(visit.id, stop.id)
        assertEquals("Private tip", stop.tips)
        assertEquals("Private directions", stop.travelNote)
        val approval = assertNotNull(f.issuedTrip).second.approvedSchedule.single()
        assertEquals(ApprovedTripStop(stop.id, stop.spotId, 1, 0, note = "  East gate  "), approval)
        assertEquals(listOf(ApprovedTripStop(stop.id, stop.spotId, 1, 0, "08:00", 30)),
            ScheduleSharing(timing = true).bind(timetable, saved))
        assertEquals(emptyList(), ScheduleSharing().bind(timetable, saved))
        assertNull(ScheduleSharing(notes = true).bind(timetable, saved.copy(stops = listOf(stop.copy(note = stop.note.trim())))))
        assertNull(ScheduleSharing(timing = true).bind(timetable, saved.copy(stops = listOf(stop.copy(spotId = "replaced")))))
    }

    @Test fun privateVisitEditsKeepAndClearNotesWithoutAnyPublicApproval() = runTest {
        val f = Fixture()
        val planner = TripPlanner(f.runtime, this, dispatcher)
        val visit = f.source.stops.single()
        val plan = f.source.schedule().day(0, listOf(visit.copy(note = "", durationMinutes = 20)))
        val copy = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(planner.save("operation", "Trip", plan)).value
        assertEquals("", copy.stops.single().note)
        assertEquals("Keep", visit.note)
        assertEquals(20, copy.stops.single().durationMinutes)
        assertEquals(emptyList(), ScheduleSharing(notes = true).bind(plan, copy))
        val updated = copy.schedule().day(0, listOf(copy.stops.single().copy(note = "Meet nearby")))
        val first = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(planner.revise(copy, updated)).value
        val clear = first.schedule().day(0, listOf(first.stops.single().copy(note = "")))
        assertEquals("", assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(planner.revise(first, clear)).value.stops.single().note)
    }

    @Test fun publicDaysKeepTheFullRangeOnlyOnceAllRoutePagesAreKnown() {
        val f = Fixture()
        val place = LocationReference("id", "City", "city", "city")
        val later = OpenTripStop(f.base.spot, place, 2, 3, note = "Meet nearby")
        val first = later.copy(position = 0, note = null, arriveTime = "08:00")
        val page = OpenTripStopPage(listOf(later, first), "more")
        assertEquals(listOf(2), page.routeDays("2028-02-28", "2028-03-01").map { it.first })
        val complete = page.copy(nextCursor = null).routeDays("2028-02-28", "2028-03-01")
        assertEquals(listOf(1, 2, 3), complete.map { it.first })
        assertEquals(listOf(first, later), complete[1].second)
        assertTrue(complete.first().second.isEmpty())
        assertTrue(complete.last().second.isEmpty())
    }

    @Test fun retryingAnInterruptedClockPatchReusesTheAcknowledgedCopy() = runTest {
        val f = Fixture()
        val planner = TripPlanner(f.runtime, this, dispatcher)
        val plan = f.source.schedule().day(0, listOf(f.source.stops.single().copy(arriveTime = "11:00")))
        f.failOnce = true
        assertEquals(CatalogResult.NetworkError, planner.save("operation", "Copy", plan))
        assertNull(f.issuedTrip)
        val response = planner.save("operation", "Copy", plan)
        assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(response)
        assertEquals("11:00", response.value.stops.single().arriveTime)
        assertEquals("Keep", response.value.stops.single().note)
        assertEquals("08:00", f.source.stops.single().arriveTime)
        assertEquals(1, f.creates)
        assertEquals(1, f.additions)
    }

    @Test fun unchangedSourceIsReusedButAStaleSelectionDoesNotOverwriteIt() = runTest {
        val f = Fixture()
        val planner = TripPlanner(f.runtime, this, dispatcher)
        val result = planner.save("operation", "Trip", f.source.schedule())
        assertEquals(CatalogResult.Ready(f.source), result)
        val old = f.source.copy(stops = f.source.stops.map { it.copy(note = "Earlier revision") })
        assertEquals(CatalogResult.HttpError(409), planner.save("operation", "Trip", old.schedule()))
        assertEquals(0, f.creates)
        assertEquals(0, f.additions)
    }
}
