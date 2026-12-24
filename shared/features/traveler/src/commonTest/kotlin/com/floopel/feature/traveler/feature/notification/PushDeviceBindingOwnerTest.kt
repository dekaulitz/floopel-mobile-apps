package com.floopel.feature.traveler.feature.notification

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PushDeviceBindingOwnerTest {
    private class Store : TripRecoveryStore {
        var value: String? = null
        override fun read() = value
        override fun write(record: String) { value = record }
        override fun clear() { value = null }
    }
    @Test fun logoutClosesDeliveryBeforeCleanupAndUsesBindingRatherThanInstallationId() = runTest {
        val store = Store()
        val calls = mutableListOf<String>()
        val registration = object : TravelerPushRegistration {
            override suspend fun registerPushDevice(installationId: String, platform: String, token: String) =
                CatalogResult.Ready(PushDeviceBinding("binding", installationId, platform))
            override suspend fun disablePushDevice(bindingId: String): CatalogResult<Unit> {
                assertNull(store.value)
                calls += bindingId
                return CatalogResult.HttpError(503)
            }
        }
        val owner = PushDeviceBindingOwner(registration, store, "installation", "android")
        owner.bind(1, "synthetic-token") { true }
        assertEquals("binding", store.value)
        assertEquals(CatalogResult.HttpError(503), owner.disable())
        assertEquals(listOf("binding"), calls)
        assertNull(owner.bindingId)
    }
    @Test fun aRegistrationFinishingAfterLogoutNeverReopensTheLocalBinding() = runTest {
        val store = Store()
        val gate = CompletableDeferred<Unit>()
        val registration = object : TravelerPushRegistration {
            override suspend fun registerPushDevice(installationId: String, platform: String, token: String): CatalogResult<PushDeviceBinding> {
                gate.await(); return CatalogResult.Ready(PushDeviceBinding("old-binding", installationId, platform))
            }
            override suspend fun disablePushDevice(bindingId: String) = CatalogResult.Ready(Unit)
        }
        val owner = PushDeviceBindingOwner(registration, store, "installation", "android")
        val result = async { owner.bind(1, "synthetic-token") { true } }
        runCurrent(); owner.invalidate(); gate.complete(Unit)
        assertEquals(CatalogResult.HttpError(401), result.await())
        assertNull(owner.bindingId)
    }
    @Test fun unchangedTokenIsIdempotentButRotationAndAccountChangesRequireNewBindings() = runTest {
        val store = Store()
        var calls = 0
        val registration = object : TravelerPushRegistration {
            override suspend fun registerPushDevice(installationId: String, platform: String, token: String) =
                CatalogResult.Ready(PushDeviceBinding("binding-${++calls}", installationId, platform))
            override suspend fun disablePushDevice(bindingId: String) = CatalogResult.Ready(Unit)
        }
        val owner = PushDeviceBindingOwner(registration, store, "installation", "android")
        owner.bind(1, "token-1") { true }; owner.bind(1, "token-1") { true }
        assertEquals(1, calls)
        owner.bind(1, "token-2") { true }; assertEquals("binding-2", owner.bindingId)
        owner.invalidate(); owner.bind(2, "token-2") { true }
        assertEquals("binding-3", owner.bindingId); assertEquals(3, calls)
    }
    @Test fun aChangedOwnerOrDeniedPermissionCannotAdoptAnotherOwnersResponse() = runTest {
        val store = Store()
        var eligible = true
        val registration = object : TravelerPushRegistration {
            override suspend fun registerPushDevice(installationId: String, platform: String, token: String): CatalogResult<PushDeviceBinding> {
                eligible = false
                return CatalogResult.Ready(PushDeviceBinding("binding", installationId, platform))
            }
            override suspend fun disablePushDevice(bindingId: String) = CatalogResult.Ready(Unit)
        }
        val owner = PushDeviceBindingOwner(registration, store, "installation", "android")
        assertEquals(CatalogResult.HttpError(401), owner.bind(1, "synthetic-token") { eligible })
        assertNull(owner.bindingId)
    }
}
