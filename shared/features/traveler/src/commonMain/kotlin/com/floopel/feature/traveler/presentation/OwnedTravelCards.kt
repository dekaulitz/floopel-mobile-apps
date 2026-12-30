package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.presentation.travelerMonths
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate
import com.floopel.feature.traveler.presentation.trip.stateLabel
import com.floopel.feature.traveler.resources.*

/** Owned lists have their own anatomy, independent of Community publication/feed cards. */
@Composable
internal fun OwnedItineraryCard(plan: OwnedItinerary, open: () -> Unit) {
    Surface(onClick = open, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().testTag("owned-plan-" + plan.id)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.fillMaxWidth().height(148.dp).clip(FloopelShape.publicationCover))
            Text(plan.title, style = MaterialTheme.typography.titleLarge)
            Body((plan.locations.map { it.name } + itinerarySummary(plan.days, plan.stops)).joinToString(" · "))
            when (plan.visibility) {
                "private" -> ReaderStatusLabel(s(Res.string.private_plan))
                "public" -> ReaderStatusLabel(s(Res.string.published))
            }
            FloopelButton(s(Res.string.itinerary_continue), open, Modifier.fillMaxWidth().testTag("owned-plan-action-" + plan.id), secondary = true)
        }
    }
}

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
