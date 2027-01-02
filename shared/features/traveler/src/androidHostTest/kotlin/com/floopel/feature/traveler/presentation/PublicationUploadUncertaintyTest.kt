package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerItineraryDistributionRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PublicationUploadUncertaintyTest {
    @Test fun unresolvedReplacementCannotPublishADifferentIntentEvenAfterReadRefresh() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler); Dispatchers.setMain(dispatcher)
        val f = TravelerFixture(); val r = f.runtime
        val distribution = object : TravelerItineraryDistributionRepository by r.distribution {
            override suspend fun uploadCover(id: String, bytes: ByteArray, mimeType: String, key: String): CatalogResult<ItineraryCoverStatus> = CatalogResult.NetworkError
        }
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, distribution, r.trips, r.notifications,
            r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        val model = TravelerViewModel(runtime, worker = dispatcher)
        val store = ViewModelStore().apply { put("test", model) }
        try {
            advanceUntilIdle(); model.open(TravelerRoute(Destination.PUBLICATION, f.planId)); advanceUntilIdle()
            model.uploadImage(TravelerImage(byteArrayOf(1), "image/png")); advanceUntilIdle()
            assertTrue(model.state.value.unknownOutcome); assertNull(model.state.value.pendingPublication.value)
            model.publish(false, true, true); model.refresh(); advanceUntilIdle(); model.publish(false, true, true); advanceUntilIdle()
            assertEquals(0, f.publicationCalls.get())
        } finally { store.clear(); Dispatchers.resetMain() }
    }
}
