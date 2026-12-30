package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.theme.FloopelShape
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
internal fun OpenTripRegistrationPanel(trip: OpenTrip, months: List<String>) {
    val label = trip.registrationLabel()
    Surface(Modifier.fillMaxWidth().testTag("open-trip-registration"), shape = FloopelShape.control,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        val style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
        val measurer = rememberTextMeasurer()
        BoxWithConstraints(Modifier.padding(16.dp)) {
            val opens = trip.registrationOpensAt
            val closes = trip.registrationClosesAt
            val period = if (opens != null && closes != null) runCatching {
                val timezone = TimeZone.of(trip.timezone)
                val start = opens.toLocalDateTime(timezone)
                val end = closes.toLocalDateTime(timezone)
                start.travelerTimestamp(months) + " – " +
                    end.travelerTimestamp(months) + " " + tripZoneAbbreviation(trip.timezone)
            }.getOrNull() else null
            val status = if (!trip.canApply && !trip.applyUnavailableReason.isNullOrBlank()) s(label)
                else s(Res.string.travel_open_places, trip.remainingParticipants)
            val capacity = s(Res.string.travel_taken_places, trip.participantCount, trip.participantLimit)
            val summary = when {
                !trip.canApply && trip.applyUnavailableReason == "full" ->
                    s(Res.string.trip_registration_full_title) + "\n" +
                        if (trip.participantCount == trip.participantLimit && trip.participantLimit > 0)
                            s(if (trip.participantLimit == 5) Res.string.trip_five_taken else Res.string.trip_registration_all_taken,
                                trip.participantLimit)
                        else capacity
                !trip.canApply && trip.applyUnavailableReason == "registration_closed" ->
                    status + "\n" + s(Res.string.trip_registration_ended)
                period == null && !trip.canApply && !trip.applyUnavailableReason.isNullOrBlank() -> status + "\n" + capacity
                else -> {
                    val spaced = "$status   ·   $capacity"
                    val places = if (measurer.measure(spaced, style, softWrap = false).size.width <= constraints.maxWidth)
                        spaced else "$status · $capacity"
                    if (period == null) places else "$places\n$period"
                }
            }
            Text(summary, style = style)
        }
    }
}

internal fun registrationDateTime(value: Instant, zone: String, months: List<String>): String? = runCatching {
    registrationDateTime(value.toLocalDateTime(TimeZone.of(zone)), months)
}.getOrNull()

internal fun registrationDateTime(local: LocalDateTime, months: List<String>): String =
    local.travelerTimestamp(months)
