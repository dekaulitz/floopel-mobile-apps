package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.FloopelRestClient
import com.floopel.feature.traveler.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class CuratedItineraryDetailTest {
    private val entry = CatalogEntry("curated", "curated", "", null, CatalogKind.ITINERARY, null)
    private fun stop(id: String, spot: String, day: Int, position: Int) = buildJsonObject {
        put("id", id); put("spot_id", spot); put("day", day); put("position", position)
        put("override_duration_min", 0); put("override_note", "Catatan"); put("override_tips", "Tips")
        put("arrive_time", "09:00"); put("travel_note", "Berjalan kaki")
        put("spot", buildJsonObject { put("id", spot); put("slug", spot); put("name", "Nama $spot")
            put("cover_hero_image", buildJsonObject { put("variants", buildJsonObject {
                put("small", buildJsonObject { put("url", "https://fixture.invalid/$spot.webp") })
            }) })
        })
    }
    private val stops = listOf(stop("c", "second", 2, 0), stop("b", "first", 1, 1), stop("a", "first", 1, 0))
    private fun detail(values: List<JsonObject>) = buildJsonObject {
        put("id", "curated"); put("source", "curated"); put("title", "Ruang hijau / Green spaces")
        put("description", "ID\n\nCerita Indonesia.\n\nEN\n\nEnglish story.")
        put("locations", JsonArray(emptyList())); put("day_count", 2); put("stop_count", values.size)
        put("allow_clone", true); put("stops", JsonArray(values))
    }
    private fun envelope(data: String) = """{"meta":{"code":"OK"},"data":$data}"""

    @Test fun detailPreservesDaysOrderOverridesAndRepeatedVisitsWithoutDuplicateCardReads() = runTest {
        val cardReads = mutableListOf<String>()
        val client = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            val data = when {
                path.endsWith("/itineraries/curated") -> JsonObject(detail(stops) + ("days" to buildJsonArray {
                    add(buildJsonObject { put("day", 2); put("title", "  Kota lama  ") })
                    add(buildJsonObject { put("day", 1); put("title", "   ") })
                    add(buildJsonObject { put("day", 3); put("title", "Di luar rute") })
                })).toString()
                path.contains("/comment-totals/") -> """{"items":[{"target_id":"first","total_comments":2},{"target_id":"second","total_comments":0}]}"""
                path.contains("/spots/") -> {
                    assertEquals("en", request.url.parameters["locale"])
                    val id = path.substringAfterLast('/'); cardReads += id
                    """{"id":"$id","slug":"$id","name":"Localized $id","reference_rating":{"origin":"ai","suppressed":false,"score":4.5}}"""
                }
                else -> error("Unexpected public read $path")
            }
            respond(envelope(data))
        }))
        try {
            val result = assertIs<CatalogResult.Ready<CatalogEntry>>(AppsTravelerCatalog(client).detail(entry, "en")).value
            assertTrue(result.detailLoaded); assertTrue(result.isCurated); assertEquals(true, result.allowClone)
            assertEquals("Green spaces", result.title); assertEquals("English story.", result.subtitle)
            assertEquals(listOf("a", "b", "c"), result.itineraryStops.map { it.id })
            assertEquals(listOf(1, 1, 2), result.itineraryStops.map { it.day })
            assertEquals(listOf(0, 1, 0), result.itineraryStops.map { it.position })
            assertEquals(mapOf(2 to "Kota lama"), result.itineraryDayTitles)
            assertEquals(setOf("first", "second"), cardReads.toSet()); assertEquals(2, cardReads.size)
            val stop = result.itineraryStops.first()
            assertEquals(0, stop.durationMinutes); assertEquals("Catatan", stop.note); assertEquals("Tips", stop.tips)
            assertEquals("09:00", stop.arriveTime); assertEquals("Berjalan kaki", stop.travelNote)
            assertEquals("first", stop.spot.id); assertEquals("first", stop.spot.slug)
            assertEquals("https://fixture.invalid/first.webp", stop.spot.coverUrl)
            assertEquals(4.5, stop.spot.aiReference?.score); assertEquals(2L, stop.spot.commentCount)
        } finally { client.close() }
    }

    @Test fun unavailableOptionalCardMetadataKeepsTheCanonicalSpotAndCoverNavigable() = runTest {
        val client = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/itineraries/curated")) respond(envelope(detail(stops).toString()))
            else respond("""{"meta":{"code":"UNAVAILABLE"},"data":null}""", HttpStatusCode.ServiceUnavailable)
        }))
        try {
            val result = assertIs<CatalogResult.Ready<CatalogEntry>>(AppsTravelerCatalog(client).detail(entry, "id")).value
            assertEquals(3, result.itineraryStops.size)
            assertEquals("https://fixture.invalid/first.webp", result.itineraryStops.first().spot.coverUrl)
            assertEquals("Nama first", result.itineraryStops.first().spot.title)
            assertNull(result.itineraryStops.first().spot.aiReference)
        } finally { client.close() }
    }

    @Test fun malformedStopsFailTheReaderInsteadOfSilentlyHidingPlaces() = runTest {
        val original = stops.first()
        val malformed = listOf(
            JsonObject(original + ("spot_id" to JsonPrimitive("different"))),
            JsonObject(original + ("day" to JsonPrimitive(0))),
            JsonObject(original + ("position" to JsonPrimitive(-1))),
            JsonObject(original + ("override_duration_min" to JsonPrimitive(-1))),
            JsonObject(original + ("override_duration_min" to JsonPrimitive("0"))),
        )
        for (invalid in malformed) {
            val client = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine {
                respond(envelope(detail(listOf(invalid)).toString()))
            }))
            try { assertEquals(CatalogResult.InvalidResponse, AppsTravelerCatalog(client).detail(entry, "id")) }
            finally { client.close() }
        }
    }
}
