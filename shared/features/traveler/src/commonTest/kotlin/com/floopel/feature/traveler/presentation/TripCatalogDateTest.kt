package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.presentation.friends.tripOpeningLabel
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class TripCatalogDateTest {
    @Test fun detailRegistrationOmitsOnlyTheYearAlreadyShownOnTheCover() {
        val names = listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus",
            "September", "Oktober", "November", "Desember")
        fun range(first: String, last: String) = tripCatalogDate(first, last, names, omitYearIf = 2027)
        assertEquals("5–15 Januari", range("2027-01-05", "2027-01-15"))
        assertEquals("15 Januari", range("2027-01-15", "2027-01-15"))
        assertEquals("30 Januari–3 Februari", range("2027-01-30", "2027-02-03"))
        assertEquals("30 Desember 2026–3 Januari 2027", range("2026-12-30", "2027-01-03"))
        assertEquals("25–30 Desember 2026", range("2026-12-25", "2026-12-30"))
    }

    private val months = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    @Test fun localDatesKeepTheirDayAcrossSingleDayMonthAndYearBoundaries() {
        assertEquals("14 Nov 2026", tripCatalogDate("2026-11-14", "2026-11-14", months))
        assertEquals("14–16 Nov 2026", tripCatalogDate("2026-11-14", "2026-11-16", months))
        assertEquals("30 Nov–2 Des 2026", tripCatalogDate("2026-11-30", "2026-12-02", months))
        assertEquals("30 Des 2026–2 Jan 2027", tripCatalogDate("2026-12-30", "2027-01-02", months))
        assertEquals("2026-02-30 – 2026-03-01", tripCatalogDate("2026-02-30", "2026-03-01", months))
    }

    @Test fun publicationAndDeadlineShareLeapDayAndPreserveLeadingZeroesInTime() {
        val date = LocalDate(2028, 2, 29)
        assertEquals("29 Feb 2028", date.travelerDate(months))
        assertEquals("29 Feb 2028 · 00.05", LocalDateTime(date, LocalTime(0, 5)).travelerTimestamp(months))
        assertEquals("29 Feb 2028", tripCatalogDate("2028-02-29", "2028-02-29", months))
    }

    @Test fun translatedMonthDoesNotChangeDateOrderOrUseLeadingZero() {
        val english = months.dropLast(1) + "Dec"
        val date = LocalDate(2026, 12, 3)
        assertEquals("3 Des 2026", date.travelerDate(months))
        assertEquals("3 Dec 2026", date.travelerDate(english))
        assertEquals("3–5 Dec 2026", tripCatalogDate("2026-12-03", "2026-12-05", english))
    }

    @Test fun storyOpeningUsesTripLocalTimeAndOnlyReformatsKnownServerDetails() {
        assertEquals("Buka 12 Jan 2027 · 09.00 WIB", tripOpeningLabel("Buka 12/01/2027 09:00 WIB", months))
        assertEquals("Opens 3 Dec 2026 · 00.05 WITA",
            tripOpeningLabel("Opens 03/12/2026 00:05 WITA", months.dropLast(1) + "Dec"))
        for (value in listOf("3 kursi tersisa", "Buka 31/02/2027 09:00 WIB", "Catatan 12/01/2027 09:00 WIB")) {
            assertEquals(value, tripOpeningLabel(value, months))
        }
    }
}
