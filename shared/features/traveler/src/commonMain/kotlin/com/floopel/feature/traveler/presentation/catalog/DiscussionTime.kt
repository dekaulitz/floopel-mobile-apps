package com.floopel.feature.traveler.presentation.catalog

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal sealed interface DiscussionTime {
    data object JustNow : DiscussionTime
    data class Minutes(val value: Int) : DiscussionTime
    data class Hours(val value: Int) : DiscussionTime
    data class Date(val value: LocalDate) : DiscussionTime
}

internal fun discussionTime(createdAt: String, now: Instant, zone: TimeZone): DiscussionTime? {
    val posted = try {
        Instant.parse(createdAt)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val age = now - posted
    return when {
        age < 1.minutes -> DiscussionTime.JustNow
        age < 1.hours -> DiscussionTime.Minutes(age.inWholeMinutes.toInt())
        age < 24.hours -> DiscussionTime.Hours(age.inWholeHours.toInt())
        else -> DiscussionTime.Date(posted.toLocalDateTime(zone).date)
    }
}
