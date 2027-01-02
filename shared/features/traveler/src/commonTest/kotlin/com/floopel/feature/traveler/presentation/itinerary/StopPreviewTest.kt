package com.floopel.feature.traveler.presentation.itinerary

import com.floopel.feature.traveler.domain.model.*
import kotlin.test.*

class StopPreviewTest {
    private val stop = OwnedStop("stop", "spot", "Stored Spot name", 1, 0, note = "Unsaved draft remains elsewhere")
    private val card = CatalogEntry("spot", "spot-slug", "Hydrated Spot", null, CatalogKind.SPOT, "https://fixture.invalid/cover.png", locationName = "Magelang")
    @Test fun missingOrBlankPreviewNameUsesTheStopLabelWhileKeepingValidImagery() {
        assertEquals("Stored Spot name", stopPreview(stop, null, "Spot").title)
        val value = stopPreview(stop, card.copy(title = "  "), "Spot")
        assertEquals("Stored Spot name", value.title); assertEquals(card.coverUrl, value.coverUrl); assertEquals(card.locationName, value.locationName)
    }
    @Test fun foreignIdsAndWrongKindsCannotEnrichTheStopPreview() {
        for (other in listOf(card.copy(id = "foreign"), card.copy(kind = CatalogKind.STORY))) {
            val value = stopPreview(stop, other, "Spot")
            assertEquals(stop.spotId, value.id); assertEquals(stop.label, value.title); assertNull(value.coverUrl)
        }
    }
    @Test fun unknownNamesUseOnlyTheProvidedLocalizedFallback() {
        assertEquals("Localized Spot", stopPreview(stop.copy(label = " "), card.copy(title = ""), "Localized Spot").title)
    }
}
