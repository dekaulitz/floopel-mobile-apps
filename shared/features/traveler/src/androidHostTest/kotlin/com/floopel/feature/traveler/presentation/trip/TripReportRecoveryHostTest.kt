package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerModerationRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TripReportRecoveryHostTest {
    private class Moderation : TravelerModerationRepository {
        var saved: TripReportIntent? = null
        val posts = mutableListOf<TripReportIntent>()
        var checks = 0
        override suspend fun pendingTripReport(tripId: String) = CatalogResult.Ready(saved?.takeIf { it.tripId == tripId })
        override suspend fun submitTripReport(intent: TripReportIntent): CatalogResult<ReportReceipt> {
            posts += intent
            saved = intent
            return if (posts.size == 1) CatalogResult.NetworkError else CatalogResult.Ready(ReportReceipt("receipt", "new"))
        }
        override suspend fun checkTripReport(intent: TripReportIntent): CatalogResult<ReportReceipt> {
            checks++
            return CatalogResult.HttpError(404, code = "NOT_FOUND")
        }
        override suspend fun completeTripReport(intent: TripReportIntent): CatalogResult<Unit> {
            assertEquals(saved, intent)
            saved = null
            return CatalogResult.Ready(Unit)
        }
        override suspend fun catalogReport(target: CatalogReportTarget, id: String, reason: CatalogReportReason,
            details: String, key: String) = CatalogResult.InvalidResponse
        override suspend fun itineraryPreview(id: String) = CatalogResult.InvalidResponse
        override suspend fun itineraryReport(id: String, reason: ItineraryReportReason, details: String, key: String) =
            CatalogResult.InvalidResponse
        override suspend fun actions() = CatalogResult.InvalidResponse
        override suspend fun appeal(actionId: String) = CatalogResult.InvalidResponse
        override suspend fun submitAppeal(actionId: String, reason: String, key: String) = CatalogResult.InvalidResponse
    }

    @Test fun aLostResponseRequiresAnOperationCheckBeforeRetryingTheExactFrozenInput() = runTest {
        val moderation = Moderation()
        val runtime = TravelerFixture().runtime.let { r -> TravelerRuntime(r.identity, r.catalog, r.itineraries,
            r.distribution, r.trips, r.notifications, r.account, r.legal, r.registration, r.publicContent,
            r.savedSpots, r.questGroups, r.newOperationKey, r.startup, moderation = moderation) }
        val planner = TripPlanner(runtime, this, StandardTestDispatcher(testScheduler))
        planner.openReport("trip")
        advanceUntilIdle()
        repeat(2) { planner.sendReport("trip", "Route", ItineraryReportReason.PRIVACY, "Original", "id") }
        advanceUntilIdle()
        assertEquals(1, moderation.posts.size)
        assertFalse(planner.report.value.retrySameIntent)
        planner.sendReport("trip", "Modified", ItineraryReportReason.SPAM, "Changed", "id")
        advanceUntilIdle()
        assertEquals(1, moderation.checks)
        assertEquals(1, moderation.posts.size)
        assertTrue(planner.report.value.retrySameIntent)
        planner.sendReport("trip", "Modified", ItineraryReportReason.SPAM, "Changed", "id")
        advanceUntilIdle()
        assertEquals(2, moderation.posts.size)
        assertEquals(moderation.posts.first(), moderation.posts.last())
        assertNotNull(moderation.saved)
        planner.acknowledgeReport("trip")
        advanceUntilIdle()
        assertNull(moderation.saved)
    }
}
