package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerTripCreationDatesTest {
    private val dispatcher = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun close() { owners.forEach(ViewModelStore::clear); dispatcher.scheduler.advanceUntilIdle(); Dispatchers.resetMain() }
    private fun model(f: TravelerFixture, trips: TravelerTripRepository = f.trips): TravelerViewModel {
        val r = f.runtime
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        return TravelerViewModel(runtime, worker = dispatcher, now = { Instant.parse("2026-11-14T16:30:00Z").toEpochMilliseconds() })
            .also { owners += ViewModelStore().apply { put("vm", it) } }
    }
    private val image = TravelerImage(byteArrayOf(1, 2), "image/png")
    @Test fun rejectsExpiredDatesBeforeCreatingOrUploadingAndAllowsCorrectedDatesExactlyOnce() = runTest {
        val f = TravelerFixture(); val m = model(f); advanceUntilIdle()
        m.open(TravelerRoute(Destination.TRIP_FORM, f.planId)); advanceUntilIdle()
        val draft = TripDraft("Testing", "2026-11-01", "2026-11-14", "Asia/Makassar")
        m.createTrip(draft, image); advanceUntilIdle()
        assertEquals("TRIP_END_DATE_IN_PAST", m.state.value.writeFailure?.code)
        assertEquals(0, f.tripCreateCalls.get()); assertEquals(0, f.bannerCalls.get())
        assertEquals(Destination.TRIP_FORM, m.state.value.route.destination)
        m.createTrip(draft.copy(endsOn = "2026-11-15"), image); advanceUntilIdle()
        assertEquals(1, f.tripCreateCalls.get()); assertEquals(1, f.bannerCalls.get())
        assertEquals(Destination.TRIP, m.state.value.route.destination)
    }
    @Test fun confirmedCreationRemainsRecoverableAfterItsDatesHavePassedWithoutDuplicatingTheTrip() = runTest {
        val f = TravelerFixture(); f.pendingCreatedTrip = f.trip; f.bannerResult = CatalogResult.NetworkError
        val m = model(f); advanceUntilIdle(); m.open(TravelerRoute(Destination.TRIP_FORM, f.planId)); advanceUntilIdle()
        m.createTrip(TripDraft("Testing", "2026-11-01", "2026-11-02", "Asia/Makassar"), image); advanceUntilIdle()
        assertEquals(0, f.tripCreateCalls.get()); assertEquals(1, f.bannerCalls.get())
        assertEquals(Destination.TRIP, m.state.value.route.destination); assertTrue(m.state.value.mediaPartial)
    }
    @Test fun serverDateRejectionNeverStartsTheBannerStageAndPreservesStructuredFeedback() = runTest {
        val f = TravelerFixture(); var creates = 0
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun create(itineraryId: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                creates++; return CatalogResult.HttpError(422, code = "VALIDATION", fieldIssues = listOf(CatalogFieldIssue("ends_on", "not_in_past")))
            }
        }
        val m = model(f, trips); advanceUntilIdle(); m.open(TravelerRoute(Destination.TRIP_FORM, f.planId)); advanceUntilIdle()
        m.createTrip(TripDraft("Testing", "2026-11-01", "2026-11-15", "Asia/Makassar"), image); advanceUntilIdle()
        assertEquals(1, creates); assertEquals(0, f.bannerCalls.get())
        assertEquals(listOf(CatalogFieldIssue("ends_on", "not_in_past")), m.state.value.writeFailure?.fields)
        assertEquals(Destination.TRIP_FORM, m.state.value.route.destination)
    }
    @Test fun aFrozenUncertainCommandIsSettledByTheServerAfterMidnightInsteadOfBeingStrandedByLocalValidation() = runTest {
        val f = TravelerFixture(); var settlements = 0
        val draft = TripDraft("Testing", "2026-11-01", "2026-11-14", "Asia/Makassar")
        f.pendingTripDraft = draft
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun create(itineraryId: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                settlements++; return CatalogResult.HttpError(422, code = "VALIDATION", fieldIssues = listOf(CatalogFieldIssue("ends_on", "not_in_past")))
            }
        }
        val m = model(f, trips); advanceUntilIdle(); m.open(TravelerRoute(Destination.TRIP_FORM, f.planId)); advanceUntilIdle()
        assertEquals(draft, m.state.value.tripRecovery.value?.draft)
        m.createTrip(draft, image); advanceUntilIdle()
        assertEquals(1, settlements); assertEquals(0, f.bannerCalls.get())
        assertEquals("VALIDATION", m.state.value.writeFailure?.code)
        assertEquals(listOf(CatalogFieldIssue("ends_on", "not_in_past")), m.state.value.writeFailure?.fields)
    }
}
