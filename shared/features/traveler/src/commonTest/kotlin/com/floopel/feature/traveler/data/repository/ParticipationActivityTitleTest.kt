package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.data.dto.QuestParticipation
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class ParticipationActivityTitleTest {
    @Test fun titlesBelongToThisParticipationAndNeverExposeLockedSteps() {
        val payload = """{
            "id":"mine","status":"active","quest_title":"Tour","quest_revision_id":"revision-1",
            "quest_execution_status":"available","completed_activity_count":1,"total_activity_count":5,
            "activities":[
                {"activity_id":"d","status":"completed","title":"  Museum "},
                {"activity_id":"a","status":"available","title":"Pasar"},
                {"activity_id":"b","status":"locked","title":"Not public"},
                {"activity_id":"c","status":"available"},
                {"activity_id":"e","status":"available","title":"  "}
            ]
        }"""
        val progress = Json.decodeFromString<QuestParticipation>(payload).reader()
        assertEquals(listOf("d", "a", "b", "c", "e"), progress.steps.keys.toList())
        assertEquals(mapOf("d" to "Museum", "a" to "Pasar"), progress.stepTitles)
    }
}
