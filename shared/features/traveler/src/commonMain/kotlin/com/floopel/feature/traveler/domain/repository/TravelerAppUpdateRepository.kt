package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.CatalogResult

/** An absent verdict remains distinct from supported. The server owns required updates. */
sealed interface AppUpdateEvaluation {
    data class Configured(val required: Boolean, val revision: String, val updateUrl: String,
        val versions: UpdateVersionNames? = null) : AppUpdateEvaluation
    data object Unconfigured : AppUpdateEvaluation
}

/** Display only. The policy is always evaluated against version codes. */
data class UpdateVersionNames(val installed: String, val minimum: String)

/** Read-only native version policy, independent of login and optional store availability. */
interface TravelerAppUpdateRepository {
    val cached: AppUpdateEvaluation.Configured? get() = null
    suspend fun check(): CatalogResult<AppUpdateEvaluation>
}

/** Public configuration snapshot, decoded against the exact installed target before reuse. */
interface AppUpdatePolicyCache {
    fun read(): String?
    fun write(snapshot: String)
}
