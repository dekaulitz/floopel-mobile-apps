package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.presentation.catalog.dateMillis
import com.floopel.feature.traveler.presentation.catalog.dateFromMillis
import com.floopel.feature.traveler.presentation.trip.localRegistrationInstant
import com.floopel.feature.traveler.presentation.trip.registrationDateTime
import kotlin.time.Instant
import kotlin.test.*

class TripCalendarConversionTest {
    @Test fun calendarDatesRoundTripWithoutTheDeviceTimezoneChangingTheDay() {
        listOf("2026-12-31", "2027-01-01", "2028-02-29").forEach { assertEquals(it, dateFromMillis(dateMillis(it))) }
        assertNull(dateMillis("2026-02-29")); assertNull(dateMillis("not-a-date"))
    }
    @Test fun registrationUsesTheTripTimezoneAndRejectsNonexistentLocalTimes() {
        assertEquals("2026-12-31T17:30:00Z", localRegistrationInstant("2027-01-01", 0, 30, "Asia/Jakarta"))
        assertNull(localRegistrationInstant("2026-03-08", 2, 30, "America/New_York"))
        assertNull(localRegistrationInstant("2026-11-14", 25, 0, "Asia/Jakarta"))
        assertNull(localRegistrationInstant("2026-11-14", 9, 0, "unknown/zone"))
    }
    @Test fun registrationDisplayConvertsUtcAcrossMidnightInsteadOfShowingTheWireValue() {
        val months = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
        assertEquals("1 Jan 2027 · 00.30", registrationDateTime(Instant.parse("2026-12-31T17:30:00Z"), "Asia/Jakarta", months))
    }
}
