package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.*

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class StoryDetailProjectionTest {
    @Test fun collectionUsesPublishedArticleTargetRatherThanMembershipIdWithoutFetchingEachMember() = runTest {
        val requests = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            requests += request.url.encodedPath
            if (request.url.encodedPath.endsWith("/comment-totals/targets/content")) {
                assertEquals(listOf("story", "story2"), request.url.parameters.getAll("target_ids"))
                return@MockEngine respond("""{"meta":{"code":"OK"},"data":{"items":[{"target_id":"story","total_comments":3}]}}""",
                    headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
            respond("""{"meta":{"code":"OK"},"data":{
                "id":"collection","slug":"city","title":"City","locations":[],"members":[
                    {"id":"row-1","target_type":"article","target":{"id":"story","slug":"culture","name":"City history"}},
                    {"id":"row-2","target_type":"article","target":null},
                    {"id":"row-3","target_type":"article","target":{"id":"unusable","slug":"","name":"Missing slug"}},
                    {"id":"row-4","target_type":"other","target":{"id":"unknown","name":"Unknown"}},
                    {"id":"row-5","target_type":"article","target":{"id":"story2","slug":"walk","name":"Walk"}}
                ]}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("http://10.0.2.2:8080", client))
            val result = catalog.detail(CatalogEntry("collection", "city", "City", null, CatalogKind.COLLECTION, null), "id")
            val members = assertIs<CatalogResult.Ready<CatalogEntry>>(result).value.related
            assertEquals(listOf("story", "story2"), members.map { it.id })
            val member = members.first()
            assertEquals(3L, member.commentCount)
            assertEquals(CatalogKind.STORY, member.kind)
            assertEquals("story", member.id)
            assertEquals("culture", member.slug)
            assertEquals("City history", member.title)
            assertEquals(2, requests.size)
            assertTrue(requests.first().endsWith("/collections/city"))
            assertTrue(requests.last().endsWith("/comment-totals/targets/content"))
        } finally { client.close() }
    }

    @Test fun spotKeepsVisitContextAndCollectionNavigationWithoutAnotherRequest() = runTest {
        val client = HttpClient(MockEngine {
            respond("""{"meta":{"code":"OK"},"data":{"id":"spot","slug":"museum","name":"Museum","category_label":"Heritage","typical_duration_min":90,"tags":["history"],"visit_notes":"Use the public entrance.","collections":[{"collection":{"id":"collection","slug":"city-heritage","locations":[],"title":"City heritage"},"editorial_note":null}],"nearby":[]}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        try {
            val entry = assertIs<CatalogResult.Ready<CatalogEntry>>(AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client)).detail(CatalogEntry("spot", "museum", "Museum", null, CatalogKind.SPOT, null), "en")).value
            assertEquals(90, entry.visitMinutes)
            assertEquals("Heritage", entry.category)
            assertEquals(listOf("history"), entry.tags)
            assertEquals("Use the public entrance.", entry.visitNotes)
            assertEquals("city-heritage", entry.collections.single().slug)
            assertEquals(CatalogKind.COLLECTION, entry.collections.single().kind)
        } finally { client.close() }
    }
    @Test fun storyKeepsAuthorMetadataFeaturedPlacesAndSafeMediaWithoutTreatingInlineGeoAsAnEntity() = runTest {
        val client = HttpClient(MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when (request.url.encodedPath) {
                "/api/apps/v1/spots/museum" -> return@MockEngine respond(
                    """{"meta":{"code":"OK"},"data":{"id":"museum","slug":"museum","name":"Museum"}}""", headers = json)
                "/api/apps/v1/locations/city" -> return@MockEngine respond(
                    """{"meta":{"code":"OK"},"data":{"id":"city","slug":"city","name":"City","level":"city"}}""", headers = json)
            }
            respond("""{"meta":{"code":"OK"},"data":{"id":"story","slug":"culture-story","locations":[],"title":"Culture story","type":"article","author":{"username":"author","profile_id":"opaque"},"published_at":"2026-10-16T00:00:00Z","reading_time_minutes":5,"tags":[{"slug":"culture","label":"Culture"}],"body_html":"<h2>Heading</h2><p>Text</p><img src=\"http://localhost:8080/media/story.png\"><img src=\"http://unsafe.invalid/image\">","cover_hero_image":{"kind":"image","alt":"Culture","variants":{"medium":{"url":"http://localhost:8080/media/story.png"}}},"media":[{"kind":"image","alt":"Culture","variants":{"medium":{"url":"http://localhost:8080/media/story.png"}}},{"kind":"image","alt":"Museum","variants":{"medium":{"url":"https://cdn.invalid/museum.png"}}}],"attachments":[{"target":"spot","spot_id":"museum","slug":"museum","label":"Museum"},{"target":"location","location_id":"city","slug":"city","label":"City"},{"target":"geo_point","geo_lat":-6.9,"geo_lng":107.6,"label":"Inline point"}]}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("http://10.0.2.2:8080", client))
            val detail = assertIs<CatalogResult.Ready<CatalogEntry>>(catalog.detail(CatalogEntry("story", "culture-story", "Culture story", null, CatalogKind.STORY, null), "en")).value
            assertEquals("author", detail.story?.authorUsername)
            assertEquals(5, detail.story?.readingMinutes)
            assertEquals(listOf("Culture"), detail.story?.tags)
            assertEquals(listOf(CatalogKind.SPOT, CatalogKind.LOCATION), detail.related.map { it.kind })
            assertEquals(2, detail.photos.size)
            assertEquals("http://10.0.2.2:8080/media/story.png", detail.coverUrl)
            assertTrue(detail.bodyHtml!!.contains("http://10.0.2.2:8080/media/story.png"))
            assertFalse(detail.bodyHtml.contains("unsafe.invalid"))
        } finally { client.close() }
    }
}
