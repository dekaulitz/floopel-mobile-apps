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
    val publicChanges: TripPublicChanges = TripPublicChanges(),
)

/** Only the organizer's public fields. A missing solo declaration is not an admission rule. */
data class TripPublicInfo(
    val meetingArea: String? = null,
    val activityLabel: String? = null,
    val soloFriendly: Boolean? = null,
) {
    fun changesFrom(previous: TripPublicInfo = TripPublicInfo()) = TripPublicChanges(
        if (meetingArea != previous.meetingArea) TripFieldChange(meetingArea) else null,
        if (activityLabel != previous.activityLabel) TripFieldChange(activityLabel) else null,
        if (soloFriendly != previous.soloFriendly) TripFieldChange(soloFriendly) else null,
    )
}

/** An absent change preserves the server value. A present change with null explicitly clears it. */
data class TripFieldChange<T>(val value: T?)

data class TripPublicChanges(
    val meetingArea: TripFieldChange<String>? = null,
    val activityLabel: TripFieldChange<String>? = null,
    val soloFriendly: TripFieldChange<Boolean>? = null,
) {
    val empty get() = meetingArea == null && activityLabel == null && soloFriendly == null
    val valid get() = validText(meetingArea?.value, 120) && validText(activityLabel?.value, 64)

    private fun validText(text: String?, limit: Int) = text == null ||
        text == text.trim() && visibleCharacterCount(text) in 1..limit && text.none { it.isISOControl() }
}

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
