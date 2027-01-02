package com.floopel.feature.traveler.domain.model

/** Location label with explicit provenance. Nearby catalog coverage is not an administrative GPS fix. */
enum class DeviceAreaSource { ADMINISTRATIVE, NEARBY_CATALOG }
data class DeviceAdministrativeArea(val city: String?, val region: String?, val country: String,
    val countryCode: String, val catalogLocation: LocationReference? = null, val source: DeviceAreaSource = DeviceAreaSource.ADMINISTRATIVE)
