package com.floopel.feature.traveler.domain.model

/** Binary-owned selectors for the proposed public version-policy contract. No account data. */
data class AndroidAppUpdateTarget(val applicationId: String, val environment: String, val channel: String,
    val versionCode: Long, val versionName: String) {
    init {
        require(applicationId.isNotBlank() && applicationId.length <= 255)
        require(environment in setOf("local", "dev", "staging", "production"))
        require(channel.matches(Regex("[a-z0-9][a-z0-9-]{0,31}")))
        require(versionCode in 1..2_100_000_000L)
    }
}
