package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.presentation.trip.compactOrderTarget
import kotlin.test.Test
import kotlin.test.assertEquals

class OrderActionLabelTest {
    @Test fun onlyDistinctVisitNamesCanUseACompactCue() {
        assertEquals("benteng", compactOrderTarget("Benteng Vredeburg", "Taman Sari"))
        assertEquals("Benteng Vredeburg", compactOrderTarget("Benteng Vredeburg", "Museum Benteng"))
        assertEquals("Taman Sari", compactOrderTarget("Taman Sari", "Taman Pintar"))
        assertEquals("Taman Sari", compactOrderTarget("Taman Sari", ""))
        assertEquals("Monas", compactOrderTarget("Monas", "Taman Sari"))
        assertEquals("TMII Jakarta", compactOrderTarget("TMII Jakarta", "Taman Sari"))
    }
}
