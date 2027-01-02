package com.floopel.feature.traveler.presentation.quest

import com.floopel.feature.traveler.domain.model.QuestCard
import com.floopel.feature.traveler.domain.model.QuestReader
import com.floopel.feature.traveler.domain.model.QuestStep
import kotlin.test.*

class QuestCatalogActivityTest {
    private val card = QuestCard("a", "a-quest", "GPS check-in", null, null, 2, emptyList(), "personal")
    private fun details(vararg kinds: String) = QuestReader(card, "", "", null, null, null, "active", "available",
        kinds.mapIndexed { i, kind -> QuestStep("visit-$i", "", kind, i + 1) }, emptyList())

    @Test fun gpsRequiresAnActualGpsStepEvenWithAnExplicitTitle() {
        val questions = QuestBrowseState().withActivities(details("question", "question"))
        assertFalse(assertNotNull(questions.known(card)).gps)
        assertTrue(assertNotNull(questions.known(card)).questionsOnly)
        val mixed = questions.withActivities(details("gps", "question"))
        assertTrue(assertNotNull(mixed.known(card)).gps)
        assertFalse(assertNotNull(mixed.known(card)).questionsOnly)
    }

    @Test fun changedIdentityAndIncompleteOrUnknownStepsCannotInheritCheckIn() {
        val state = QuestBrowseState().withActivities(details("gps", "gps"))
        assertNull(state.known(card.copy(id = "b")))
        assertNull(state.known(card.copy(slug = "other")))
        assertNull(state.known(card.copy(activityCount = 3)))
        assertNull(state.withActivities(details("gps")).known(card))
        assertNull(state.withActivities(details("gps", "unknown")).known(card))
    }
}
