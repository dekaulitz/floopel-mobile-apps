package com.floopel.feature.traveler.presentation.trip

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import org.jetbrains.compose.resources.stringArrayResource
import com.floopel.feature.traveler.domain.model.OpenTrip
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Use the server window reason, never the phone clock. */
internal fun OpenTrip.registrationLabel() = when (applyUnavailableReason) {
    "registration_not_open" -> Res.string.trip_registration_not_open
    "registration_closed" -> Res.string.trip_registration_closed
    "full" -> Res.string.trip_registration_full
    "pending_application" -> Res.string.trip_registration_pending
    "trip_closed", "schedule_ended", "trip_unavailable" -> Res.string.trip_registration_unavailable
    else -> if (canApply) Res.string.trip_registration_open else Res.string.trip_registration_heading
}

@Composable
internal fun OpenTripRegistrationRow(trip: OpenTrip) {
    val months = stringArrayResource(Res.array.calendar_months_long)
    val zone = runCatching { TimeZone.of(trip.timezone) }.getOrNull()
    val opens = trip.registrationOpensAt
    val closes = trip.registrationClosesAt
    val start = zone?.let { opens?.toLocalDateTime(it) }
    val end = zone?.let { closes?.toLocalDateTime(it) }
    // The departure date in the cover gives the year only for windows in that same year.
    val year = trip.startsOn.substringBefore('-').toIntOrNull()
    val window = if (start != null && end != null && start < end) {
        tripCatalogDate(start.date.toString(), end.date.toString(), months, omitYearIf = year)
    } else null
    val reason = trip.applyUnavailableReason.takeUnless { trip.canApply }
    val (title, hint) = when (reason) {
        "full" -> s(Res.string.trip_registration_full_title) to when {
            trip.participantCount != trip.participantLimit || trip.participantLimit <= 0 -> null
            trip.participantLimit == 5 -> s(Res.string.trip_five_taken)
            else -> s(Res.string.trip_registration_all_taken, trip.participantLimit)
        }
        "registration_closed" -> s(Res.string.trip_registration_closed) to s(Res.string.trip_registration_ended)
        "registration_not_open" -> {
            if (start != null && opens != null)
                s(Res.string.market_public_opens, registrationDateTime(start, months), tripZoneAbbreviation(zone, opens)) to
                    s(Res.string.journal_period_waiting)
            else s(Res.string.trip_registration_not_open) to null
        }
        "pending_application", "trip_closed", "schedule_ended", "trip_unavailable" ->
            s(trip.registrationLabel()) to window
        else -> if (window != null && end != null && closes != null) {
            val clock = end.hour.toString().padStart(2, '0') + "." + end.minute.toString().padStart(2, '0') +
                " " + tripZoneAbbreviation(zone, closes)
            val deadline = tripCatalogDate(end.date.toString(), end.date.toString(), months,
                omitYearIf = year.takeIf { start?.year == end.year })
            s(Res.string.market_public_registration, window) to s(Res.string.market_public_deadline, clock, deadline)
        } else s(trip.registrationLabel()) to null
    }
    val description = if (start != null && window != null && reason == null) registrationDateTime(start, months) else null
    MarketInfo("registration_calendar", title, hint, Modifier.testTag("open-trip-registration").semantics {
        if (description != null) stateDescription = description
    })
}

internal fun registrationDateTime(value: Instant, zone: String, months: List<String>): String? = runCatching {
    registrationDateTime(value.toLocalDateTime(TimeZone.of(zone)), months)
}.getOrNull()

internal fun registrationDateTime(local: LocalDateTime, months: List<String>): String =
    local.travelerTimestamp(months)
