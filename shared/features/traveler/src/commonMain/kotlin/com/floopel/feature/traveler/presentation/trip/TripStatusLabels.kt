package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.StringResource

/** Schedule comes from the authorized server projection, independently of lifecycle and the phone clock. */
internal fun TravelerTrip.stateLabel(): StringResource = when (status) {
    TripStatus.CANCELLED -> Res.string.trip_cancelled
    TripStatus.COMPLETED -> Res.string.trip_completed
    TripStatus.ACTIVE -> when (capabilities?.schedule) {
        OpenTripSchedule.UPCOMING -> Res.string.trip_scheduled
        OpenTripSchedule.ONGOING -> Res.string.trip_ongoing
        OpenTripSchedule.ENDED -> Res.string.trip_awaiting_completion
        else -> Res.string.trip_schedule_unavailable
    }
}

internal fun TravelerTrip.homeTitle(): StringResource = when (capabilities?.schedule) {
    OpenTripSchedule.UPCOMING -> Res.string.trip_upcoming_heading
    OpenTripSchedule.ONGOING -> Res.string.trip_ongoing_heading
    OpenTripSchedule.ENDED -> Res.string.trip_pending_heading
    else -> Res.string.trip_current_heading
}
