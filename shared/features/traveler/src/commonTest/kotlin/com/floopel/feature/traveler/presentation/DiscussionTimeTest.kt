package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.presentation.catalog.DiscussionTime
import com.floopel.feature.traveler.presentation.catalog.discussionTime
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class DiscussionTimeTest {
    private val created = "2026-12-31T18:30:00Z"
    private val jakarta = TimeZone.of("Asia/Jakarta")
    private fun at(seconds: Int) = discussionTime(created, Instant.parse(created) + seconds.seconds, jakarta)

    @Test fun elapsedTimeUsesWholeMinutesAndHours() {
        assertEquals(DiscussionTime.JustNow, at(-2))
        assertEquals(DiscussionTime.JustNow, at(59))
        assertEquals(DiscussionTime.Minutes(1), at(60))
        assertEquals(DiscussionTime.Minutes(59), at(3599))
        assertEquals(DiscussionTime.Hours(1), at(3600))
        assertEquals(DiscussionTime.Hours(23), at(86399))
    }

    @Test fun dayOldCommentsUseThePostingDateInTheDeviceTimeZone() {
        assertEquals(DiscussionTime.Date(LocalDate(2027, 1, 1)), at(86400))
        assertEquals(DiscussionTime.Date(LocalDate(2026, 12, 31)),
            discussionTime("2027-01-01T01:30:00+07:00", Instant.parse("2027-01-03T00:00:00Z"), TimeZone.UTC))
    }

    @Test fun badTimestampDoesNotInventAnAge() {
        assertNull(discussionTime("", Instant.parse(created), jakarta))
        assertNull(discussionTime("invalid", Instant.parse(created), jakarta))
    }
}
