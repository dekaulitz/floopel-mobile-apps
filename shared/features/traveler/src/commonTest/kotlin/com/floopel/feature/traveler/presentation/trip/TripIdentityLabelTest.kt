package com.floopel.feature.traveler.presentation.trip

import kotlin.test.*

class TripIdentityLabelTest {
    @Test fun publicIdentityHandlesEmptyAndWhitespaceWithoutFetchingPrivateNames() {
        assertEquals("Nadia", tripIdentityLabel(" Nadia ", "nadia", "Traveler"))
        assertEquals("@nadia", tripIdentityLabel("  ", " nadia ", "Traveler"))
        assertEquals("@nadia", tripIdentityLabel("", "@nadia", "Traveler"))
        assertEquals("Traveler", tripIdentityLabel("", "", "Traveler"))
    }
}
