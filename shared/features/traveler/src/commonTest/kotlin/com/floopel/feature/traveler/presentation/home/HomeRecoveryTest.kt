package com.floopel.feature.traveler.presentation.home

import com.floopel.feature.traveler.presentation.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeRecoveryTest {
    @Test fun retriesOnlyIncludeVisibleFailedReadsAndNeverPendingOrSuccessfulOnes() {
        val offline = ReadFailure()
        val cooldown = ReadFailure(429, retryAtMillis = 10_000)
        val home = HomeState(
            spots = ReadState(failure = offline),
            areaSpots = ReadState(value = emptyList()),
            locations = ReadState(failure = offline, loading = true),
            collections = ReadState(failure = offline),
            stories = ReadState(value = emptyList()),
            weekend = ReadState(failure = cooldown),
        )
        assertEquals(mapOf(HomeSection.WEEKEND to cooldown, HomeSection.COLLECTIONS to offline),
            home.failedRails(local = true, partial = false))
        assertEquals(listOf(HomeSection.SPOTS, HomeSection.WEEKEND, HomeSection.COLLECTIONS),
            home.failedRails(local = false, partial = false).keys.toList())
        assertEquals(mapOf(HomeSection.WEEKEND to cooldown), home.failedRails(local = false, partial = true))
    }

    @Test fun simultaneousOutagesOnlyOpenTheRelevantSummary() {
        val home = HomeState(spots = ReadState(failure = ReadFailure(503)), collections = ReadState(failure = ReadFailure()))
        val state = TravelerState(home = home)
        assertTrue(state.offerHomeRecovery(HomeSection.SPOTS))
        assertTrue(state.offerHomeRecovery(HomeSection.COLLECTIONS))
        assertFalse(state.offerHomeRecovery(HomeSection.WEEKEND))
        assertFalse(state.offerHomeRecovery(HomeSection.LOCATIONS))
        val articles = TravelerState(home = HomeState(stories = ReadState(failure = ReadFailure()),
            weekend = ReadState(failure = ReadFailure(503))))
        assertTrue(articles.offerHomeRecovery(HomeSection.ARTICLES))
        assertTrue(articles.offerHomeRecovery(HomeSection.WEEKEND))
        assertFalse(articles.offerHomeRecovery(HomeSection.SPOTS))
    }

    @Test fun partialReadsCachedResultsAndClientErrorsKeepTheNormalFeed() {
        val home = HomeState(collections = ReadState(failure = ReadFailure(503)))
        fun eligible(h: HomeState) = TravelerState(home = h).offerHomeRecovery(HomeSection.COLLECTIONS)
        assertFalse(eligible(home))
        val pending = home.copy(spots = ReadState(loading = true))
        assertTrue(eligible(pending))
        assertFalse(TravelerState(home = pending).offerHomeRecovery(HomeSection.SPOTS))
        assertFalse(eligible(pending.copy(collections = ReadState(failure = ReadFailure(429)))))
        assertFalse(eligible(home.copy(spots = ReadState(emptyList(), failure = ReadFailure(503)))))
        for (code in listOf(401, 403, 404, 429, 502))
            assertFalse(eligible(home.copy(spots = ReadState(failure = ReadFailure(code)))))
    }
}
