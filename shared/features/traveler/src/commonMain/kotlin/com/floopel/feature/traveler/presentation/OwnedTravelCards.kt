package com.floopel.feature.traveler.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate
import com.floopel.feature.traveler.presentation.trip.stateLabel
import com.floopel.feature.traveler.resources.*

/** Owned lists have their own anatomy, independent of Community publication/feed cards. */
@Composable
internal fun OwnedTripCard(trip: TravelerTrip, compact: Boolean = false, open: () -> Unit) {
    val months = travelerMonths()
    val role = s(when (trip.role) {
        TripCallerRole.ORGANIZER -> Res.string.trip_organizer
        TripCallerRole.PARTICIPANT -> Res.string.trip_participant
        TripCallerRole.INVITEE -> Res.string.trip_invitee
    })
    val subtitle = listOf(s(trip.stateLabel()), tripCatalogDate(trip.startsOn, trip.endsOn, months), role).joinToString(" · ")
    val modifier = Modifier.testTag("owned-trip-" + trip.id)
    if (compact) JournalLink(trip.name, "profile_route", subtitle, modifier = modifier, compact = true, open = open)
    else JournalLink(trip.name, com.floopel.core.designsystem.icons.FloopelIcons.Route, subtitle, modifier = modifier, open = open)
}
