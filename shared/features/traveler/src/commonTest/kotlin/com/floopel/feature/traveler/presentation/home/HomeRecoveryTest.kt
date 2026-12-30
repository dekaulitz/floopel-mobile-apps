package com.floopel.feature.traveler.presentation.home

import com.floopel.feature.traveler.presentation.*
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeRecoveryTest {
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
