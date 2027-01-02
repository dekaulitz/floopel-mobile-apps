package com.floopel.feature.traveler.presentation.friends

import com.floopel.feature.traveler.presentation.travelerTimestamp
import kotlinx.datetime.LocalDateTime

// Apps returns this opening time in the Trip's local zone inside the localized details field.
// Only convert the two known server templates. Never reinterpret an author's text or a UTC offset.
private val opening = Regex("""(Buka|Opens) (\d{2})/(\d{2})/(\d{4}) (\d{2}):(\d{2}) ([A-Z0-9:+-]+)""")

internal fun tripOpeningLabel(details: String, months: List<String>): String {
    val (prefix, day, month, year, hour, minute, zone) = opening.matchEntire(details)?.destructured ?: return details
    val local = try {
        LocalDateTime(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt())
    } catch (_: IllegalArgumentException) {
        return details
    }
    return "$prefix ${local.travelerTimestamp(months)} $zone"
}
