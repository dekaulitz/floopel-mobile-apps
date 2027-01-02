package com.floopel.feature.traveler.domain.model

/** Discovery criteria; personal admission filtering requires native identity and never changes gameplay eligibility. */
data class QuestDiscoveryFilter(
    val minXP: Int? = null,
    val maxXP: Int? = null,
    val locationId: String? = null,
    val locationName: String? = null,
    val participationMode: String? = null,
    val excludeTaken: Boolean = false,
    val availability: String? = null,
    val checkInOnly: Boolean = false,
) {
    init {
        require(participationMode == null || participationMode in setOf("personal", "group"))
        require(availability == null || availability in setOf("active", "upcoming", "ended"))
    }
}
