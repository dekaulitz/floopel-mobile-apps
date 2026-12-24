package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.links.*
import kotlin.test.*

class TravelerPublicLinksTest {
    private val links = TravelerPublicLinks("https://traveler.example.test")

    @Test fun sharedTripContainsThePublicWebReaderUrlInsteadOfOnlyTheCaption() {
        assertEquals("Trip Bali\n\nhttps://traveler.example.test/id/open-trips/trip-id",
            links.text(TravelerPublicTarget.OpenTrip("trip-id"), "id", "Trip Bali"))
        assertEquals(TravelerPublicLink("id", TravelerPublicTarget.OpenTrip("trip-id")),
            links.parse("https://traveler.example.test/id/open-trips/trip-id?utm_source=share#overview"))
    }

    @Test fun publicRoutesUseTheWebIdentityAndEncodeRawSegmentsExactlyOnce() {
        val cases = listOf(
            TravelerPublicTarget.Spot("jalan braga") to "spots/jalan%20braga",
            TravelerPublicTarget.Quest("budaya-城") to "quests/budaya-%E5%9F%8E",
            TravelerPublicTarget.Profile("nadia_jelajah") to "u/nadia_jelajah",
            TravelerPublicTarget.Publication("dua-hari") to "public-itineraries/dua-hari",
        )
        cases.forEach { (target, path) ->
            assertEquals("https://traveler.example.test/en/$path", links.url(target, "en"))
            assertEquals(TravelerPublicLink("en", target), links.parse(requireNotNull(links.url(target, "en"))))
        }
    }

    @Test fun anotherEnvironmentOrAuthorityCannotBeHandledAsAnAppLink() {
        listOf(
            "https://other.example.test/id/spots/braga",
            "http://traveler.example.test/id/spots/braga",
            "https://traveler.example.test.evil.test/id/spots/braga",
            "https://traveler.example.test@evil.test/id/spots/braga",
            "https://user:password@traveler.example.test/id/spots/braga",
            "https://traveler.example.test:8443/id/spots/braga",
            "//traveler.example.test/id/spots/braga",
        ).forEach { assertNull(links.parse(it), it) }
    }

    @Test fun privatePathsTraversalAndEncodedSeparatorsNeverOpenAPublicReader() {
        listOf(
            "/id/trips/private-id", "/id/itineraries/owner-id", "/id/shared-itineraries/bearer",
            "/id/spots/../u/nadia", "/id/spots/%2e%2e", "/id/spots/%2fsecret",
            "/id/spots/%5csecret", "/id/spots/%252fsecret", "/id/spots/%00",
            "/id/spots/%XY", "/id//spots/braga", "/fr/spots/braga", "/id/spots/",
        ).forEach { assertNull(links.parse("https://traveler.example.test$it"), it) }
    }

    @Test fun missingOrInvalidConfigurationNeverFallsBackToProduction() {
        listOf("", "http://localhost:3000", "https://example.test/path", "https://example.test?a=b",
            "https://example.test#fragment", "https://user@example.test").forEach { origin ->
            val disabled = TravelerPublicLinks(origin)
            assertNull(disabled.url(TravelerPublicTarget.OpenTrip("trip-id"), "id"))
            assertNull(disabled.parse("https://floopel.com/id/open-trips/trip-id"))
        }
        assertNull(links.url(TravelerPublicTarget.Spot("%2F"), "id"))
        assertNull(links.url(TravelerPublicTarget.Profile("@nadia"), "id"))
    }
}
