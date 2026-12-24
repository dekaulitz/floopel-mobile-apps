package com.floopel.feature.traveler.feature.notification

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import kotlinx.coroutines.CancellationException

/** Main-dispatcher confined owner. Persist only the active binding ID in encrypted native storage. */
class PushDeviceBindingOwner(private val registration: TravelerPushRegistration, private val store: TripRecoveryStore,
    private val installationId: String, private val platform: String) {
    private var revision = 0L
    private var activeToken: String? = null
    private var activeGeneration: Long? = null
    val bindingId: String? get() = store.read()

    /** Closes local delivery eligibility immediately, before any cleanup network request. */
    fun invalidate(): String? {
        revision++
        activeToken = null
        activeGeneration = null
        val previous = store.read()
        store.clear()
        return previous
    }
    suspend fun bind(generation: Long, token: String, stillEligible: () -> Boolean): CatalogResult<PushDeviceBinding> {
        if (!stillEligible()) return CatalogResult.HttpError(401)
        val previous = bindingId
        if (previous != null && activeGeneration == generation && activeToken == token)
            return CatalogResult.Ready(PushDeviceBinding(previous, installationId, platform))
        val ticket = revision
        val result = registration.registerPushDevice(installationId, platform, token)
        if (ticket != revision || !stillEligible()) return CatalogResult.HttpError(401)
        if (result is CatalogResult.Ready) {
            if (result.value.installationId != installationId || result.value.platform != platform || result.value.id.isBlank())
                return CatalogResult.InvalidResponse
            store.write(result.value.id)
            activeToken = token
            activeGeneration = generation
        }
        return result
    }
    suspend fun disable(): CatalogResult<Unit> {
        val previous = invalidate() ?: return CatalogResult.Ready(Unit)
        return try { registration.disablePushDevice(previous) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { CatalogResult.NetworkError }
    }
}
