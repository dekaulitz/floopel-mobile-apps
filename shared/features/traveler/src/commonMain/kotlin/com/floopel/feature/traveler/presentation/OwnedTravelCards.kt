package com.floopel.feature.traveler.presentation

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
import org.jetbrains.compose.resources.stringArrayResource

/** Owned lists have their own anatomy, independent of Community publication/feed cards. */
@Composable
internal fun OwnedItineraryCard(plan: OwnedItinerary, open: () -> Unit) {
    Surface(onClick = open, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().testTag("owned-plan-" + plan.id)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.fillMaxWidth().height(148.dp).clip(FloopelShape.publicationCover))
            Text(plan.title, style = MaterialTheme.typography.titleLarge)
            Body((plan.locations.map { it.name } + s(Res.string.itinerary_summary, plan.days, plan.stops)).joinToString(" · "))
            when (plan.visibility) {
                "private" -> ReaderStatusLabel(s(Res.string.private_plan))
                "public" -> ReaderStatusLabel(s(Res.string.published))
            }
            FloopelButton(s(Res.string.itinerary_continue), open, Modifier.fillMaxWidth().testTag("owned-plan-action-" + plan.id), secondary = true)
        }
    }
}

@Composable
internal fun OwnedTripCard(trip: TravelerTrip, open: () -> Unit) {
    val months = stringArrayResource(Res.array.calendar_months_short)
    Surface(onClick = open, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().testTag("owned-trip-" + trip.id)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Media(trip.bannerPhoto?.url, Modifier.fillMaxWidth().height(148.dp).clip(FloopelShape.publicationCover))
            Text(trip.name, style = MaterialTheme.typography.titleLarge)
            ReaderStatusLabel(s(trip.stateLabel()), filled = trip.status == TripStatus.ACTIVE &&
                trip.capabilities?.schedule in setOf(OpenTripSchedule.UPCOMING, OpenTripSchedule.ONGOING))
            Body((listOf(tripCatalogDate(trip.startsOn, trip.endsOn, months)) + trip.locations.map { it.name }).joinToString(" · "))
            Body(s(when (trip.role) {
                TripCallerRole.ORGANIZER -> Res.string.trip_organizer
                TripCallerRole.PARTICIPANT -> Res.string.trip_participant
                TripCallerRole.INVITEE -> Res.string.trip_invitee
            }) + " · " + s(Res.string.trip_list_participants, trip.participantCount))
            FloopelButton(s(Res.string.trip_view), open, secondary = true)
        }
    }
}
