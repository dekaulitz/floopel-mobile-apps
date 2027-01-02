package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.domain.model.CatalogEntry
import com.floopel.feature.traveler.domain.model.CatalogKind
import com.floopel.feature.traveler.domain.model.OwnedItinerary
import com.floopel.feature.traveler.domain.model.OwnedItineraryDetail
import com.floopel.feature.traveler.domain.model.OwnedStop
import kotlin.test.*

class TripScheduleTest {
    private val first = OwnedStop("first", "one", "Park", 1, 0, note = "Private", arriveTime = "09:00")
    private val second = OwnedStop("second", "two", "Museum", 1, 1, durationMinutes = 0, arriveTime = "11:00")
    private val third = OwnedStop("third", "three", "Beach", 2, 0, arriveTime = "09:00")
    private val source = OwnedItineraryDetail(OwnedItinerary("source", "Route", 2, 3, emptyList(), isOwner = true),
        listOf(first, second, third), mapOf(1 to "City", 2 to "Coast"))

    @Test fun reorderingKeepsClockSlotsAndDoesNotRewriteTheSource() {
        val route = source.schedule()
        val moved = assertNotNull(route.move(0, 1, 0, 0))
        assertEquals(listOf("two", "one", "three"), moved.stops.map { it.spotId })
        assertEquals(listOf("09:00", "11:00", "09:00"), moved.stops.map { it.arriveTime })
        assertEquals("Private", moved.stops[1].note)
        assertEquals(0, moved.stops[0].durationMinutes)
        assertEquals(listOf(first, second, third), source.stops)
        assertEquals("Coast", moved.moveDay(1, 0).days.first().title)
    }

    @Test fun movingAcrossDaysRejectsDuplicatesAndImpossibleTimes() {
        val route = source.schedule()
        val moved = assertNotNull(route.move(0, 0, 1))
        assertEquals("11:00", moved.stops.last().arriveTime)
        assertEquals(2, moved.stops.last().day)
        val full = route.day(1, listOf(third.copy(arriveTime = "23:59")))
        assertNull(full.move(0, 0, 1, 1))
        val duplicate = route.day(1, listOf(third.copy(spotId = first.spotId)))
        assertNull(duplicate.move(0, 0, 1))
        assertEquals(first, duplicate.stops.first())
    }

    @Test fun removingDaysRequiresAllTransfersToBeAccountedForAndUnique() {
        val plan = source.schedule()
        assertNull(plan.withoutDay(0, 1, listOf(first)))
        assertNull(plan.withoutDay(0, 1, listOf(first, second)))
        val moved = assertNotNull(plan.withoutDay(0, 1, listOf(first.copy(arriveTime = "08:00"), second)))
        assertEquals(listOf("one", "three", "two"), moved.stops.map { it.spotId })
        assertTrue(moved.stops.all { it.day == 1 })
        assertEquals("Coast", moved.days.single().title)
        assertNull(moved.withoutDay(0, null, emptyList()))
        val dropped = assertNotNull(plan.withoutDay(0, null, emptyList()))
        assertEquals(listOf("Beach"), dropped.stops.map { it.label })
    }

    @Test fun pickerAddsInTapOrderAndNeverRepeatsASpotWithinOneDay() {
        val cards = listOf("b", "a", "a").map { CatalogEntry(it, it, it, null, CatalogKind.SPOT, null) }
        val plan = TripSchedule().append(0, cards)
        assertEquals(listOf("b", "a"), plan.stops.map { it.spotId })
        assertEquals(listOf("09:00", "11:00"), plan.stops.map { it.arriveTime })
        assertEquals(-1, plan.invalidDay)
        assertEquals(0, plan.day(0, listOf(second, first)).invalidDay)
        assertEquals(0, plan.day(0, listOf(first.copy(arriveTime = ""))).invalidDay)
    }

    @Test fun datesAreInclusiveThroughLeapDaysAndCalendarYearBoundaries() {
        assertEquals(1, dayCount("2028-02-29", "2028-02-29"))
        assertEquals(3, dayCount("2028-02-28", "2028-03-01"))
        assertEquals("2029-01-01", travelDay("2028-12-31", 1))
        assertEquals(0, dayCount("2029-01-01", "2028-12-31"))
        val gaps = source.copy(stops = listOf(first, third.copy(day = 4)), dayTitles = mapOf(5 to "Free"))
        assertEquals(5, gaps.schedule().days.size)
        assertTrue(gaps.schedule().days[2].visits.isEmpty())
    }

    @Test fun switchingSourcesPreservesTheOtherDraftAndTheManualDateRange() {
        val editor = RouteEditor()
        editor.start(null, false, "Asia/Jakarta")
        editor.name = "My trip"
        editor.dates("2027-01-30", "2027-02-01")
        editor.change(editor.schedule.day(1, listOf(first)), 1)
        editor.choose(source)
        editor.visibility(true)
        assertEquals("My trip", editor.name)
        assertEquals(3, editor.schedule.days.size)
        assertEquals("2027-02-01", editor.end)
        editor.choose(null)
        assertTrue(editor.isPublic)
        assertEquals(1, editor.selected)
        assertEquals("one", editor.schedule.stops.single().spotId)
        assertEquals(source, editor.previous)
    }
}
