package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerAccountRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSaveRecoveryTest {
    private val dispatcher = StandardTestDispatcher()
    private val stores = mutableListOf<ViewModelStore>()
    @BeforeTest fun before() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun after() { stores.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private class Fixture {
        val base = TravelerFixture()
        var profile = PersonalProfile("Nadia", "Simulasi", "nadia_simulasi", "ID", profileId = "owner")
        var writes = 0
        var serverCommitted = true
        var writeResult: CatalogResult<PersonalProfile> = CatalogResult.NetworkError
        val account = object : TravelerAccountRepository by base.runtime.account {
            override suspend fun profile() = CatalogResult.Ready(profile)
            override suspend fun nationalities(locale: String) = CatalogResult.Ready(listOf(NationalityOption("ID", "Indonesia")))
            override suspend fun updateProfile(previous: PersonalProfile, changed: PersonalProfile): CatalogResult<PersonalProfile> {
                writes++; if (serverCommitted) profile = changed
                return writeResult
            }
        }
        val runtime = base.runtime.let { r -> TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips,
            r.notifications, account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup) }
    }
    private fun model(f: Fixture) = TravelerViewModel(f.runtime, worker = dispatcher).also { stores += ViewModelStore().apply { put("test", it) } }
    @Test fun responseLostAfterCommitIsConfirmedByReadbackWithoutRepeatingThePatch() = runTest {
        val f = Fixture(); val model = model(f); advanceUntilIdle(); model.open(TravelerRoute(Destination.PROFILE_EDIT)); advanceUntilIdle()
        model.saveProfile(f.profile.copy(username = "nadia_changed")); advanceUntilIdle()
        assertTrue(model.state.value.unknownOutcome); model.retryProfileSave(); advanceUntilIdle(); assertEquals(1, f.writes)
        model.checkProfileSaveOutcome(); advanceUntilIdle()
        assertFalse(model.state.value.unknownOutcome); assertTrue(model.state.value.saved); assertNull(model.state.value.writeFailure)
        assertEquals("nadia_changed", model.state.value.profile.value?.username); assertEquals(1, f.writes)
    }
    @Test fun anUnconfirmedReadDoesNotClaimSuccessOrAutomaticallyRetryAnUnknownWrite() = runTest {
        val f = Fixture(); f.serverCommitted = false
        val model = model(f); advanceUntilIdle(); model.open(TravelerRoute(Destination.PROFILE_EDIT)); advanceUntilIdle()
        model.saveProfile(f.profile.copy(username = "nadia_changed")); advanceUntilIdle()
        model.checkProfileSaveOutcome(); advanceUntilIdle()
        assertTrue(model.state.value.unknownOutcome); assertFalse(model.state.value.saved); assertEquals(1, f.writes)
        f.base.identityState.value = TravelerIdentityView(generation = 2); advanceUntilIdle()
        model.retryProfileSave(); model.checkProfileSaveOutcome(); advanceUntilIdle()
        assertEquals(Destination.LOGIN, model.state.value.route.destination); assertEquals(1, f.writes)
    }
}
