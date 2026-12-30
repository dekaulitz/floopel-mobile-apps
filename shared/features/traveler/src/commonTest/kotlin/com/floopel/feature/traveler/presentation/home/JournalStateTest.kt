package com.floopel.feature.traveler.presentation.home

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.HomeState
import com.floopel.feature.traveler.presentation.ReadFailure
import com.floopel.feature.traveler.presentation.ReadState
import kotlinx.datetime.TimeZone
import kotlin.test.*
import kotlin.time.Instant

class JournalStateTest {
    @Test fun localLoadingUsesOnlyDiscoveryCoversForTheSameLocation() {
        val other = CatalogEntry("s1", "remote", "Remote", null, CatalogKind.SPOT, "remote.jpg", locationId = "other")
        val nearby = other.copy(id = "s2", locationId = "here", coverUrl = "nearby.jpg")
        val state = HomeState(areaId = "here", areaSpots = ReadState(loading = true),
            spots = ReadState(listOf(other, nearby)))
        assertEquals("nearby.jpg", state.homeCover(local = true))
        assertEquals("remote.jpg", state.homeCover(local = false))
        assertNull(state.copy(areaId = "unknown").homeCover(local = true))
        assertNull(state.copy(areaSpots = ReadState(failure = ReadFailure(404))).homeCover(local = true))
        val loaded = state.copy(areaSpots = ReadState(listOf(nearby.copy(coverUrl = "local.jpg"))))
        assertEquals("local.jpg", loaded.homeCover(local = true))
    }

    @Test fun onlyAnEntirelyPendingHomeUsesTheInitialPlaceholders() {
        val pending = HomeState(spots = ReadState(loading = true), locations = ReadState(loading = true),
            collections = ReadState(loading = true), stories = ReadState(loading = true),
            weekend = ReadState(loading = true), routes = ReadState(loading = true))
        assertTrue(pending.awaitingFirstSections(local = false))
        assertFalse(pending.awaitingFirstSections(local = true))
        assertTrue(pending.copy(areaSpots = ReadState(loading = true)).awaitingFirstSections(local = true))
        assertFalse(pending.copy(stories = ReadState(emptyList(), loading = true)).awaitingFirstSections(local = false))
        assertFalse(pending.copy(collections = ReadState(failure = ReadFailure(503))).awaitingFirstSections(local = false))
        assertFalse(HomeState().awaitingFirstSections(local = false))
    }

    @Test fun localWeekendSpansMonthsAndChangesOnlyAfterSunday() {
        val sunday = Instant.parse("2026-02-01T17:30:00Z").toEpochMilliseconds()
        val utc = weekendQuery(sunday, TimeZone.UTC)
        assertEquals("2026-01-31", utc.fromDate)
        assertEquals("2026-02-01", utc.toDate)
        assertEquals(3, utc.limit)
        val monday = weekendQuery(sunday, TimeZone.of("+07:00"))
        assertEquals("2026-02-07", monday.fromDate)
        assertEquals("2026-02-08", monday.toDate)
    }

    @Test fun staleAreaAndEmptyResultsAllowGlobalButLocalFailureIsActionable() {
        val spot = CatalogEntry("spot", "slug", "Spot", null, CatalogKind.SPOT, null)
        val home = HomeState(areaId = "a", areaSpots = ReadState(listOf(spot)))
        assertTrue(home.showAreaSpots("a"))
        assertFalse(home.showAreaSpots("b"))
        assertFalse(home.showAreaSpots(null))
        assertTrue(home.copy(areaSpots = ReadState(loading = true)).showAreaSpots("a"))
        assertTrue(home.copy(areaSpots = ReadState(failure = ReadFailure(503))).showAreaSpots("a"))
        assertFalse(home.copy(areaSpots = ReadState(emptyList())).showAreaSpots("a"))
    }

    @Test fun carouselUsesOwnerParticipationOrderEvenWhenTwoQuestsShareATitle() {
        val first = QuestRunning("p1", "Trip", "active", 1, 2, emptyMap(), executionStatus = "suspended")
        val second = first.copy(id = "p2", executionStatus = "available")
        val passport = TravelerPassport(100, 1, "Explorer", emptyList(), listOf(first,
            first.copy(id = "old", status = "completed"), second, first, second.copy(id = "")))
        val owner = TravelerIdentityView(signedIn = true, passport = passport)
        assertEquals(listOf(first, second), owner.homeQuests())
        assertTrue(owner.copy(signedIn = false).homeQuests().isEmpty())
        assertTrue(owner.copy(passport = null, running = second).homeQuests().isEmpty())
    }
}
