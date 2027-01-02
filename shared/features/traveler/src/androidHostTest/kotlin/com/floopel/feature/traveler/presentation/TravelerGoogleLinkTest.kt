package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.CredentialCapabilities
import com.floopel.feature.traveler.domain.model.GoogleSignInChallenge
import com.floopel.feature.traveler.domain.model.TravelerIdentityView
import com.floopel.feature.traveler.domain.repository.TravelerAccountRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerGoogleLinkTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private val base = TravelerFixture()
    private var issued = 0
    private var submissions = 0
    private var connected = false
    private var canReadStatus = true
    private val challenge = GoogleSignInChallenge("A".repeat(43), "B".repeat(42) + "A")
    private val account = object : TravelerAccountRepository by base.runtime.account {
        override suspend fun security(): CatalogResult<CredentialCapabilities> =
            if (canReadStatus) CatalogResult.Ready(CredentialCapabilities(true, connected)) else CatalogResult.NetworkError

        override suspend fun requestGoogleLinkChallenge(expectedGeneration: Long): CatalogResult<GoogleSignInChallenge> {
            assertEquals(base.identityState.value.generation, expectedGeneration)
            issued++
            return CatalogResult.Ready(challenge)
        }

        override suspend fun linkGoogleIdentity(currentPassword: String, idToken: String, challengeId: String,
            expectedGeneration: Long): CatalogResult<Unit> {
            assertEquals(base.identityState.value.generation, expectedGeneration)
            assertEquals(challenge.id, challengeId)
            submissions++
            connected = true
            canReadStatus = false
            return CatalogResult.NetworkError
        }
    }

    @BeforeTest fun before() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun after() { store.clear(); Dispatchers.resetMain() }

    private fun model(): TravelerViewModel {
        val r = base.runtime
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips, r.notifications,
            account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        return TravelerViewModel(runtime, worker = dispatcher).also { store.put("traveler", it) }
    }

    @Test fun googleLinkChecksUtf8BeforeAnyChallengeOrAccountSelection() = runTest {
        val model = model()
        advanceUntilIdle()
        model.open(TravelerRoute(Destination.PROFILE_SECURITY))
        advanceUntilIdle()
        val before = issued
        model.linkProfileGoogle("é".repeat(36) + "a") { error("Overlong password opened Google") }
        advanceUntilIdle()
        assertEquals(before, issued)
        assertEquals(0, submissions)
        assertTrue(com.floopel.feature.traveler.domain.model.validGoogleLinkPassword("é".repeat(36)))
    }

    @Test fun aLostCompletionReadsServerStatusBeforeAllowingAnotherAttempt() = runTest {
        val model = model()
        advanceUntilIdle()
        model.open(TravelerRoute(Destination.PROFILE_SECURITY))
        advanceUntilIdle()

        model.linkProfileGoogle("fixture-password") { nonce -> assertEquals(challenge.nonce, nonce); null }
        assertEquals(0, submissions)
        assertFalse(model.state.value.googleLink.inProgress)

        model.linkProfileGoogle("fixture-password") { "fixture-google-token" }
        advanceUntilIdle()
        assertTrue(model.state.value.googleLink.awaitingStatus)
        assertEquals(false, model.state.value.security.value?.googleConnected)
        model.linkProfileGoogle("fixture-password") { error("An unresolved completion cannot reopen Google") }
        assertEquals(2, issued)
        assertEquals(1, submissions)

        canReadStatus = true
        model.refresh()
        advanceUntilIdle()
        assertEquals(true, model.state.value.security.value?.googleConnected)
        assertFalse(model.state.value.googleLink.awaitingStatus)
        assertEquals(1, submissions)
    }

    @Test fun aProviderCallbackCannotLinkAnAccountAfterItsSessionChanges() = runTest {
        val model = model()
        advanceUntilIdle()
        model.open(TravelerRoute(Destination.PROFILE_SECURITY))
        advanceUntilIdle()

        model.linkProfileGoogle("fixture-password") {
            base.identityState.value = TravelerIdentityView(generation = 2)
            "fixture-google-token"
        }
        advanceUntilIdle()
        assertEquals(0, submissions)
        assertEquals(Destination.LOGIN, model.state.value.route.destination)
        assertFalse(model.state.value.googleLink.awaitingStatus)
    }
}
