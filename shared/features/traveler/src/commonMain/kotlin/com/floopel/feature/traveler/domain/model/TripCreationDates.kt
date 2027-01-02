package com.floopel.feature.traveler.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

enum class TripCreationDateIssue(val code: String) {
    INVALID_RANGE("TRIP_DATES_INVALID"), INVALID_TIMEZONE("TRIP_TIMEZONE_INVALID"), END_IN_PAST("TRIP_END_DATE_IN_PAST")
}

/** Creation follows the itinerary timezone. A past start remains valid when the Trip ends today or later. */
fun tripCreationDateIssue(start: String, end: String, timezone: String, now: Instant): TripCreationDateIssue? {
    val zone = runCatching { TimeZone.of(timezone) }.getOrNull() ?: return TripCreationDateIssue.INVALID_TIMEZONE
    val dates = runCatching { LocalDate.parse(start) to LocalDate.parse(end) }.getOrNull()
        ?: return TripCreationDateIssue.INVALID_RANGE
    return when {
        dates.second < dates.first -> TripCreationDateIssue.INVALID_RANGE
        dates.second < now.toLocalDateTime(zone).date -> TripCreationDateIssue.END_IN_PAST
        else -> null
    }
}

/** The backend accepts a close at the following local midnight, including DST changes. */
internal fun tripRegistrationDeadline(endsOn: String, timezone: String): Instant? = runCatching {
    LocalDate.parse(endsOn).plus(1, DateTimeUnit.DAY).atStartOfDayIn(TimeZone.of(timezone))
}.getOrNull()

internal fun registrationEndsWithinTrip(closes: String, endsOn: String, timezone: String): Boolean = runCatching {
    val end = tripRegistrationDeadline(endsOn, timezone) ?: return false
    Instant.parse(closes) <= end
}.getOrDefault(false)
