package com.floopel.feature.traveler.domain.model

/** A creation intent asserts the first Spot's actual zone; no device or regional default is inferred. */
data class TripDraft(
    val name: String,
    val startsOn: String,
    val endsOn: String,
    val timezone: String = "",
    val visibility: TripVisibility = TripVisibility.PRIVATE,
    val registrationOpensAt: String? = null,
    val registrationClosesAt: String? = null,
    val approvedDescription: String? = null,
    val approvedSchedule: List<ApprovedTripStop> = emptyList(),
)

/** Only the organizer's explicit selections, bound to the saved itinerary revision. */
data class ApprovedTripStop(
    val stopId: String,
    val spotId: String,
    val day: Int,
    val position: Int,
    val arriveTime: String? = null,
    val durationMinutes: Int? = null,
    val note: String? = null,
) {
    fun matches(stop: OwnedStop): Boolean =
        stopId == stop.id && spotId == stop.spotId && day == stop.day && position == stop.position &&
            (arriveTime == null || arriveTime == stop.arriveTime) &&
            (durationMinutes == null || durationMinutes == stop.durationMinutes) &&
            (note == null || note == stop.note)
}
