package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.FloopelRestClient
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.home.collectionPhotos
import com.floopel.feature.traveler.presentation.home.dayRoutes
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class JournalCatalogTest {
    private suspend fun withCatalog(
        data: String,
        test: suspend (AppsTravelerCatalog, List<Url>) -> Unit,
    ) {
        val requests = mutableListOf<Url>()
        val client = HttpClient(MockEngine { request ->
            requests += request.url
            if (request.url.encodedPath.contains("comment-totals")) return@MockEngine respond(
                """{"meta":{"code":"OK"},"data":{"items":[]}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
            respond("""{"meta":{"code":"OK","pagination":{"page":1,"per_page":20,"total":3,"total_pages":1}},"data":$data}""",
                headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        try {
            test(AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client)), requests)
        } finally {
            client.close()
        }
    }

    @Test fun onlyHomeRequestsOneDayAndRejectsUnrelatedRowsFromOlderServers() = runTest {
        withCatalog("""[
            {"id":"long","title":"Two days","locations":[],"source":"curated","day_count":2},
            {"id":"one","title":"One day","locations":[],"source":"curated","day_count":1,"stop_count":2},
            {"id":"other","title":"Another plan","locations":[],"source":"traveler","day_count":1}
        ]""") { catalog, requests ->
            val page = assertIs<CatalogResult.Ready<CatalogPage>>(
                catalog.curatedItineraries("", null, "id", 1, oneDayOnly = true)).value
            assertEquals("/api/apps/v1/itineraries", requests.single().encodedPath)
            assertEquals("curated", requests.single().parameters["source"])
            assertEquals("1", requests.single().parameters["day_count"])
            val route = page.items.dayRoutes().single()
            assertEquals("one", route.id)
            assertEquals(2, route.spotCount)
            catalog.curatedItineraries("", null, "id", 1)
            val pages = requests.filter { it.encodedPath.endsWith("/itineraries") }
            assertEquals(2, pages.size)
            assertNull(pages.last().parameters["day_count"])
            assertTrue(requests.any { it.encodedPath.contains("comment-totals") })
        }
    }

    @Test fun homeCitiesPreserveZeroDistinctFromUnknownWithoutExtraRequests() = runTest {
        withCatalog("""[
            {"id":"a","name":"One","level":"city","parent_id":"province","counts":{"spots":0}},
            {"id":"b","name":"Two","level":"city","counts":{"stories":4}},
            {"id":"c","name":"Three","level":"city","counts":{"spots":17}}
        ]""") { catalog, requests ->
            val cities = assertIs<CatalogResult.Ready<List<CatalogEntry>>>(catalog.topLocations("id", 4, citiesOnly = true)).value
            assertEquals("city", requests.single().parameters["level"])
            assertEquals("4", requests.single().parameters["per_page"])
            assertEquals(listOf(0, null, 17), cities.map { it.spotCount })
        }
    }

    @Test fun cityDirectoryResolvesSharedProvinceOnceWithoutDroppingCitiesWhenLookupFails() = runTest {
        for (offline in listOf(false, true)) {
            val calls = mutableListOf<Url>()
            val client = HttpClient(MockEngine { request ->
                val url = request.url
                calls += url
                val cities = url.parameters["level"] == "city"
                if (!cities && offline) return@MockEngine respond("", HttpStatusCode.ServiceUnavailable)
                val data = if (cities) """[
                    {"id":"a","level":"city","name":"One","parent_id":"province","counts":{"spots":0}},
                    {"id":"b","level":"city","name":"Two","parent_id":"province","counts":{"spots":4}}
                ]""" else """[{"id":"province","name":"Shared province","level":"region"}]"""
                respond("""{"meta":{"code":"LOCATIONS","pagination":{"page":1,"per_page":${if(cities) 20 else 100},"total":${if(cities) 2 else 1},"total_pages":1}},"data":$data}""",
                    headers = headersOf(HttpHeaders.ContentType, "application/json"))
            })
            try {
                val catalog = AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client))
                val rows = assertIs<CatalogResult.Ready<CatalogPage>>(catalog.cityPage("id", 1)).value.items
                assertEquals(listOf(0, 4), rows.map { it.spotCount })
                assertTrue(rows.all { it.locationName == if (offline) null else "Shared province" })
                assertEquals(listOf("city", "region"), calls.map { it.parameters["level"] })
                assertEquals(listOf("20", "100"), calls.map { it.parameters["per_page"] })
            } finally { client.close() }
        }
    }

    @Test fun searchResultsChoosePublicCardMediaWithoutReadingEverySpot() = runTest {
        withCatalog("""{"groups":[{"kind":"spot","items":[
            {"kind":"spot","id":"one","slug":"park","name":"Park","cover_hero_image":{"variants":{
                "thumb":{"url":"https://fixture.invalid/t.webp"},"medium":{"url":"https://fixture.invalid/m.webp"},
                "small":{"url":"https://fixture.invalid/s.webp"}}}},
            {"kind":"spot","id":"two","slug":"park-2","name":"Park 2","cover_hero_image":{"variants":{
                "thumb":{"url":"https://fixture.invalid/t.webp"}}}},
            {"kind":"spot","id":"three","slug":"park-3","name":"Park 3","cover_hero_image":null}
        ]}]}""") { catalog, calls ->
            val rows = assertIs<CatalogResult.Ready<List<CatalogEntry>>>(catalog.search("park", "id")).value
            assertEquals(listOf("https://fixture.invalid/m.webp", "https://fixture.invalid/t.webp", null), rows.map { it.coverUrl })
            assertEquals(1, calls.count { it.encodedPath.endsWith("/search") })
            assertFalse(calls.any { it.encodedPath.contains("/spots/") })
        }
    }

    @Test fun collectionCountsDirectSpotsAndUsesDistinctSmallPreviewsOrCover() = runTest {
        val root = "https://fixture.invalid"
        val cover = """{"variants":{"medium":{"url":"$root/cover.jpg"}}}"""
        val photo = """{"id":"one","variants":{"small":{"url":"$root/one.jpg"},"medium":{"url":"$root/large.jpg"}}}"""
        withCatalog("""[
            {"id":"a","title":"Mixed","locations":[],"member_count":7,"spot_count":3,"cover_image":$cover,
             "preview_images":[$photo,$photo,{"id":"two","variants":{"thumb":{"url":"$root/two.jpg"}}},
                {"id":"bad","variants":{"small":{"url":"file:///invalid"}}}]},
            {"id":"b","title":"No photo","locations":[],"member_count":2,"spot_count":1,"cover_image":null},
            {"id":"c","title":"Old server","locations":[],"member_count":5,"preview_images":[],"cover_image":$cover}
        ]""") { catalog, requests ->
            val entries = assertIs<CatalogResult.Ready<List<CatalogEntry>>>(catalog.collections("id", 20)).value
            assertEquals("/api/apps/v1/collections", requests.single().encodedPath)
            assertEquals(listOf(3, 1, null), entries.map { it.spotCount })
            assertEquals(listOf(7, 2, 5), entries.map { it.memberCount })
            assertEquals(listOf("$root/one.jpg", "$root/two.jpg"), entries[0].collectionPhotos())
            assertTrue(entries[1].collectionPhotos().isEmpty())
            assertEquals(listOf("$root/cover.jpg"), entries[2].collectionPhotos())
        }
    }
}
