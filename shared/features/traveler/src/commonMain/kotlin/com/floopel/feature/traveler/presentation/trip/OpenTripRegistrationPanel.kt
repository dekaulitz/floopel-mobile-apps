package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.OpenTrip
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Status copy comes from server capabilities/reasons, never authorizes admission using a phone clock. */
@Composable
internal fun OpenTripRegistrationPanel(trip: OpenTrip, months: List<String>) {
    val label = when (trip.applyUnavailableReason) {
        "registration_not_open" -> Res.string.trip_registration_not_open
        "registration_closed" -> Res.string.trip_registration_closed
        "full" -> Res.string.trip_registration_full
        "pending_application" -> Res.string.trip_registration_pending
        "trip_closed", "schedule_ended", "trip_unavailable" -> Res.string.trip_registration_unavailable
        else -> if (trip.canApply) Res.string.trip_registration_open else Res.string.trip_registration_heading
    }
    Surface(Modifier.fillMaxWidth().testTag("open-trip-registration"), shape = FloopelShape.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s(label), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Column {
                if (trip.registrationOpensAt != null && trip.registrationClosesAt != null) {
                    val start = registrationDateTime(trip.registrationOpensAt, trip.timezone, months)
                    val end = registrationDateTime(trip.registrationClosesAt, trip.timezone, months)
                    if (start != null && end != null) Body(start + "–" + end + " · " + trip.timezone)
                }
                Body(s(Res.string.trip_admission_body))
            }
        }
    }
}

internal fun registrationDateTime(value: Instant, zone: String, months: List<String>): String? = runCatching {
    registrationDateTime(value.toLocalDateTime(TimeZone.of(zone)), months)
}.getOrNull()

internal fun registrationDateTime(local: LocalDateTime, months: List<String>, includeYear: Boolean = true, separator: String = ", "): String {
    val date = local.date.toString()
    return tripCatalogDate(date, date, months, includeYear) + separator +
        local.hour.toString().padStart(2, '0') + "." + local.minute.toString().padStart(2, '0')
}
