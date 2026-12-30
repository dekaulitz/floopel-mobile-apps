package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.FloopelRestClient
import com.floopel.feature.traveler.data.dto.QuestDetail
import com.floopel.feature.traveler.data.dto.QuestParticipation
import com.floopel.feature.traveler.data.dto.QuestSummary
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.serialization.json.Json
import kotlin.test.*
import kotlin.time.Instant

class QuestCoverTest {
    private val client = HttpClient(MockEngine { error("The mapper must not fetch a cover") })
    private val media = FloopelRestClient("https://fixture.invalid", client)
    private val fields = """"id":"quest","slug":"walk","title":"Walk","availability":"active",
        "execution_status":"available","locations":[],"quota":null,
        "reward_preview":{"xp":20,"badge":{"id":"badge","code":"badge","name":"Badge","image":{"url":"https://fixture.invalid/badge"}}}"""
    private fun catalog(cover: String) = Json.decodeFromString<QuestSummary>(
        """{$fields,"activity_count":2$cover}""").reader(media).card
    private fun detail(cover: String) = Json.decodeFromString<QuestDetail>(
        """{$fields,"description":"Description","proof_summary":"Proof","activities":[]$cover}""").reader(media).card
    private fun joined(cover: String) = Json.decodeFromString<QuestParticipation>(
        """{"id":"p","quest_title":"Walk","quest_revision_id":"earlier","quest_execution_status":"available",
        "status":"active","completed_activity_count":0,"total_activity_count":2$cover}""").reader(media)

    @Test fun onlyExplicitSequentialOrderEnablesOrderedPreview() {
        fun read(order: String) = Json.decodeFromString<QuestDetail>(
            """{$fields,"description":"Description","proof_summary":"Proof","activities":[]$order}""").reader(media)
        assertTrue(read(""","activity_order":"sequential"""").sequential)
        assertFalse(read(""","activity_order":"free"""").sequential)
        assertFalse(read(""","activity_order":"unknown"""").sequential)
        assertFalse(read("").sequential)
    }

    @AfterTest fun close() = client.close()

    @Test fun absentNullAndUnusableCoversDoNotFallBackToBadgesOrOtherObjects() {
        for (cover in listOf("", ""","cover_image":null""",
            ""","cover_image":{"variants":{"small":{"url":"file:///invalid"},"thumb":{"url":"https://fixture.invalid/image","expires_at":"bad"}}}""")) {
            assertTrue(catalog(cover).covers.isEmpty())
            assertNotNull(catalog(cover).badgeUrl)
            assertTrue(detail(cover).covers.isEmpty())
            assertTrue(joined(cover).covers.isEmpty())
        }
    }

    @Test fun publicAndJoinedRevisionsUseTheirOwnVariantsAndRespectExpiry() {
        val current = ""","cover_image":{"variants":{
            "thumb":{"url":"https://fixture.invalid/thumb","expires_at":null},
            "small":{"url":"https://fixture.invalid/small","expires_at":"2026-12-01T00:00:00Z"},
            "medium":{"url":"https://fixture.invalid/medium"},
            "large":{"url":"https://fixture.invalid/large"}}}"""
        val earlier = ""","cover_image":{"variants":{"small":{"url":"https://fixture.invalid/earlier"}}}"""
        val card = catalog(current)
        assertEquals("https://fixture.invalid/small", card.covers.first().url)
        val expiry = Instant.parse("2026-12-01T00:00:00Z")
        assertEquals("https://fixture.invalid/thumb", card.covers.first { it.availableAt(expiry) }.url)
        assertEquals("https://fixture.invalid/large", detail(current).covers.first().url)
        assertEquals("https://fixture.invalid/earlier", joined(earlier).covers.single().url)
        assertTrue(joined("").covers.isEmpty())
    }
}
