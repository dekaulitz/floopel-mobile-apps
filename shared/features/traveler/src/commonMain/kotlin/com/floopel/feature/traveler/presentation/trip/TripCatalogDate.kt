package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.presentation.travelerDate
import kotlinx.datetime.LocalDate

/** A Trip is scheduled in local calendar days, independent of the device time zone. */
internal fun tripCatalogDate(start: String, end: String, months: List<String>, omitYearIf: Int? = null): String {
    if (months.size != 12 || !validTripDates(start, end)) return if (start == end) start else "$start – $end"
    val first = LocalDate.parse(start)
    val last = LocalDate.parse(end)
    val through = if (first.year == last.year && last.year == omitYearIf)
        "${last.day} ${months[last.month.ordinal]}" else last.travelerDate(months)
    return when {
        first == last -> through
        first.year != last.year -> "${first.travelerDate(months)}–$through"
        first.month != last.month -> "${first.day} ${months[first.month.ordinal]}–$through"
        else -> "${first.day}–$through"
    }
}
