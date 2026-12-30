package com.floopel.feature.traveler.data.remote

import com.floopel.feature.traveler.core.network.*
import com.floopel.feature.traveler.data.repository.AppsTravelerCatalog
import com.floopel.feature.traveler.data.repository.reader
import com.floopel.feature.traveler.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlin.test.*
import kotlinx.coroutines.test.runTest

class DiscoveryCriteriaTest {
    @Test fun catalogIncludesOnlyPublicSummariesAndNeedsNoQuestionOrDetailRequests() = runTest {
        val paths = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            paths += request.url.encodedPath
            val cases = listOf(
                ""","question_count":2,"description":"  Promenade en ville.  ","has_gps":false""",
                ""","question_count":1,"description":"Mixed","has_gps":true""",
                ""","question_count":0,"description":"","has_gps":true""",
                ""","question_count":null,"description":null""",
                "",
                ""","question_count":3""",
                ""","question_count":2,"has_gps":true""",
            )
            val rows = cases.mapIndexed { index, fields ->
                """{"id":"q$index","slug":"walk-$index","title":"Walk","availability":"active","is_taken":false,"execution_status":"available","activity_count":2,"reward_preview":{"xp":100,"badge":null},"quota":null,"locations":[]$fields}"""
            }.joinToString()
            respond("""{"meta":{"pagination":{"page":1,"total":7,"total_pages":1}},"data":[$rows]}""")
        })
        try {
            val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
            val media = api.catalogTransport()
            for (token in listOf(null, "fixture-token")) {
                val page = api.quests(1, "en", QuestDiscoveryFilter(), token)
                val items = page.items.map { it.reader(media) }
                assertEquals(listOf(2, 1, 0, null, null, null, 2), items.map { it.questionCount })
                assertEquals(listOf("Promenade en ville.", "Mixed", null, null, null, null, null), items.map { it.description })
                assertEquals(listOf("q0"), items.filter { it.questionsOnly }.map { it.id })
                assertEquals(7, page.pagination.total)
            }
            assertEquals(listOf("/api/apps/v1/gamification/quests", "/api/apps/v1/gamification/me/quests"), paths)
        } finally { client.close() }
    }

    @Test fun checkInUsesServerPagesAndRejectsUnfilteredLegacyResponses() = runTest {
        val requests = mutableListOf<Url>()
        var marker = ""","has_gps":true"""
        var empty = false
        val client = HttpClient(MockEngine { request ->
            val url = request.url
            requests += url
            val page = url.parameters["page"]!!.toInt()
            val row = """{"id":"item-$page","slug":"walk-$page","title":"Walk","is_taken":false,"availability":"active","execution_status":"available","activity_count":2,"reward_preview":{"xp":100,"badge":null},"quota":null,"locations":[]$marker}"""
            val data = if (empty) "[]" else "[$row]"
            val pages = if (empty) 0 else 2
            val total = if (empty) 0 else 21
            respond("""{"meta":{"code":"OK","pagination":{"page":$page,"total":$total,"total_pages":$pages}},"data":$data}""")
        })
        try {
            val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
            val filter = QuestDiscoveryFilter(10, 200, "00000000-0000-4000-8000-000000000001",
                participationMode = "personal", availability = "active", checkInOnly = true)
            val first = api.quests(1, "id", filter)
            assertEquals(true, first.items.single().hasGps)
            assertEquals(21, first.pagination.total)
            assertEquals(2, first.pagination.totalPages)
            assertEquals("/api/apps/v1/gamification/quests", requests.single().encodedPath)
            val next = api.quests(2, "id", filter.copy(excludeTaken = true), "fixture-token")
            assertEquals("item-2", next.items.single().id)
            assertEquals(2, requests.size)
            assertEquals("/api/apps/v1/gamification/me/quests", requests.last().encodedPath)
            assertEquals("true", requests.last().parameters["exclude_taken"])
            for ((index, request) in requests.withIndex()) {
                val params = request.parameters
                assertEquals(listOf("true"), params.getAll("has_gps"))
                assertEquals((index + 1).toString(), params["page"])
                assertEquals("10", params["min_xp"])
                assertEquals("200", params["max_xp"])
                assertEquals("personal", params["participation_mode"])
                assertEquals("active", params["status"])
                assertEquals(filter.locationId, params["location_id"])
                assertTrue(params.names().none { it in setOf("lat", "lng", "radius", "radius_m") })
            }
            empty = true
            val none = api.quests(1, "id", filter)
            assertTrue(none.items.isEmpty())
            assertEquals(0, none.pagination.total)
            empty = false
            for (value in listOf("false", "null", "\"true\"", null)) {
                marker = value?.let { ""","has_gps":$it""" }.orEmpty()
                assertEquals(502, assertFailsWith<ApiFailure> { api.quests(1, "id", filter) }.status)
            }
            assertNull(api.quests(1, "id").items.single().hasGps)
            assertNull(requests.last().parameters["has_gps"])
        } finally { client.close() }
    }

    @Test fun untakenEntryUsesOwnedQueryWithoutChangingTheGeneralCatalog() = runTest {
        val requests = mutableListOf<Url>()
        var taken = "false"
        val client = HttpClient(MockEngine { request ->
            requests += request.url
            val data = """[{"id":"quest","slug":"coffee","title":"Coffee","is_taken":$taken,"availability":"active","execution_status":"available","activity_count":4,"reward_preview":{"xp":100,"badge":null},"quota":null,"locations":[]}]"""
            respond("""{"meta":{"code":"OK","pagination":{"page":1,"total_pages":1}},"data":$data}""")
        })
        try {
            val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
            val filter = QuestDiscoveryFilter(locationId = "00000000-0000-4000-8000-000000000001", locationName = "Bali", excludeTaken = true, availability = "active")
            assertFalse(api.quests(1, "id", filter, "fixture-token").items.single().isTaken!!)
            assertEquals("/api/apps/v1/gamification/me/quests", requests.last().encodedPath)
            assertEquals("true", requests.last().parameters["exclude_taken"])
            assertEquals("active", requests.last().parameters["status"])
            assertEquals(filter.locationId, requests.last().parameters["location_id"])
            for (invalid in listOf("true", "null", "\"false\"")) {
                taken = invalid
                assertEquals(502, assertFailsWith<ApiFailure> { api.quests(1, "id", filter, "fixture-token") }.status)
            }
            api.quests(1, "id", filter.copy(excludeTaken = false), "fixture-token")
            assertNull(requests.last().parameters["exclude_taken"])
            val count = requests.size
            assertFailsWith<IllegalArgumentException> { api.quests(1, "id", filter) }
            assertEquals(count, requests.size)
        } finally { client.close() }
    }
    @Test
    fun questCriteriaAreSentToTheServerBeforePagination() = runTest {
        val requests = mutableListOf<Url>()
        val client =
            HttpClient(
                MockEngine { request ->
                    requests += request.url
                    respond(
                        """{"meta":{"code":"QUESTS","pagination":{"page":2,"total_pages":3}},"data":[]}"""
                    )
                }
            )
        try {
            val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
            val region = "00000000-0000-4000-8000-000000000001"
            val page = api.quests(2, "id", QuestDiscoveryFilter(0, 500, region, "Bali"))
            assertEquals(2, page.pagination.page)
            val query = requests.single().parameters
            assertEquals("0", query["min_xp"])
            assertEquals("500", query["max_xp"])
            assertEquals(region, query["location_id"])
            assertEquals("20", query["per_page"])
            assertNull(query["location_name"])
            api.quests(1, "en")
            assertNull(requests.last().parameters["min_xp"])
            assertNull(requests.last().parameters["location_id"])
        } finally {
            client.close()
        }
    }

    @Test
    fun invalidQuestBoundsAndLocationIdsNeverReachTransport() = runTest {
        var reads = 0
        val client =
            HttpClient(
                MockEngine {
                    reads++
                    error("Invalid criteria reached transport")
                }
            )
        try {
            val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
            for (filter in
                listOf(
                    QuestDiscoveryFilter(-1),
                    QuestDiscoveryFilter(maxXP = -1),
                    QuestDiscoveryFilter(500, 100),
                    QuestDiscoveryFilter(locationId = "../private"),
                )) {
                assertFailsWith<IllegalArgumentException> { api.quests(1, "en", filter) }
            }
            assertEquals(0, reads)
        } finally {
            client.close()
        }
    }

    @Test
    fun itineraryPicksCombineTrimmedSearchRegionAndAuthoritativePage() = runTest {
        val requests = mutableListOf<Url>()
        val client =
            HttpClient(
                MockEngine { request ->
                    requests += request.url
                    respond(
                        """{"meta":{"code":"ITINERARIES","pagination":{"page":2,"total_pages":4}},"data":[]}"""
                    )
                }
            )
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client))
            val result =
                assertIs<CatalogResult.Ready<CatalogPage>>(
                        catalog.curatedItineraries("  museum & park  ", "region", "id", 2, sortByTitle = true)
                    )
                    .value
            assertEquals(4, result.totalPages)
            assertEquals("curated", requests.single().parameters["source"])
            assertEquals("title_asc", requests.single().parameters["sort"])
            assertEquals("museum & park", requests.single().parameters["q"])
            assertEquals("region", requests.single().parameters["location_id"])
            assertEquals(
                CatalogResult.HttpError(422),
                catalog.curatedItineraries("x".repeat(161), null, "id", 1),
            )
            assertEquals(1, requests.size)
        } finally {
            client.close()
        }
    }
}
