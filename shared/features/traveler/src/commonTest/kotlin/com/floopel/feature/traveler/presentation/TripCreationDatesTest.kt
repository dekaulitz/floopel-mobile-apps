package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.*
import kotlin.test.*
import kotlin.time.Instant

class TripCreationDatesTest {
    private val now = Instant.parse("2026-11-14T16:30:00Z")
    @Test fun usesTheTripTimezoneAcrossMidnightRatherThanTheDeviceOrUtcDate() {
        assertEquals(TripCreationDateIssue.END_IN_PAST, tripCreationDateIssue("2026-11-01", "2026-11-14", "Asia/Makassar", now))
        assertNull(tripCreationDateIssue("2026-11-01", "2026-11-14", "Asia/Jakarta", now))
        assertNull(tripCreationDateIssue("2026-11-01", "2026-11-15", "Asia/Makassar", now))
    }
    @Test fun aPastStartIsAllowedWhenTheEndIsTodayOrLater() {
        assertNull(tripCreationDateIssue("2026-11-01", "2026-11-15", "Asia/Makassar", now))
        assertNull(tripCreationDateIssue("2026-11-15", "2026-11-15", "Asia/Makassar", now))
        assertEquals(TripCreationDateIssue.END_IN_PAST, tripCreationDateIssue("2026-11-01", "2026-11-02", "Asia/Makassar", now))
    }
    @Test fun invalidRangesAndMissingTimezoneNeverBecomeAValidCreation() {
        assertEquals(TripCreationDateIssue.INVALID_RANGE, tripCreationDateIssue("2026-11-16", "2026-11-15", "Asia/Makassar", now))
        assertEquals(TripCreationDateIssue.INVALID_RANGE, tripCreationDateIssue("2026-02-29", "2026-11-15", "Asia/Makassar", now))
        assertEquals(TripCreationDateIssue.INVALID_TIMEZONE, tripCreationDateIssue("2026-11-15", "2026-11-15", "", now))
    }
    @Test fun registrationClosesByTheNextLocalMidnightEvenOnADaylightSavingTransition() {
        assertTrue(registrationEndsWithinTrip("2026-03-09T07:00:00Z", "2026-03-08", "America/Los_Angeles"))
        assertFalse(registrationEndsWithinTrip("2026-03-09T07:00:01Z", "2026-03-08", "America/Los_Angeles"))
    }
}
